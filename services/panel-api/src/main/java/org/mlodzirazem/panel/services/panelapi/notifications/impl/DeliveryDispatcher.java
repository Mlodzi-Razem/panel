/*
 * Copyright (C) 2026 Stowarzyszenie Młodzi Razem
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.mlodzirazem.panel.services.panelapi.notifications.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.community.ChatCard;
import org.mlodzirazem.panel.services.panelapi.community.ChatSpaceClient;
import org.mlodzirazem.panel.services.panelapi.community.CommunityBackendException;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailDispatch;
import org.mlodzirazem.panel.services.panelapi.mail.api.TransactionalMail;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationKind;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationProperties;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Sends the outward deliveries (Google Chat direct messages, e-mail, digests, organ space posts). Every attempt is
 * recorded on its row: SENT, SKIPPED (a reason code: dry-run, switched off, no address) or, after the allowed attempts,
 * FAILED; a transient failure keeps the row PENDING with the next attempt after a growing delay and the error as a code.
 * Chat respects the quiet hours (the message waits) and a minimum interval between two messages; e-mail ignores the
 * quiet hours. Nothing is thrown to the caller (the Modulith listener), so an event never stays incomplete for a failure
 * that is already on the row. Logs carry the kind and the recipient number only.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class DeliveryDispatcher {
    private static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Pattern CODE = Pattern.compile("[A-Z0-9_]{1,64}");
    private static final int BATCH = 50;

    private final JdbcClient jdbc;
    private final ChatSpaceClient chat;
    private final TransactionalMail mail;
    private final NotificationProperties properties;
    private final Clock clock;
    private final TransactionTemplate tx;

    private record Delivery(long id, long notificationId, String channel, String mode, int attempts) {
    }

    private record Subject(long memberId, NotificationKind kind, Map<String, String> params, String link,
                           @Nullable String email) {
    }

    private Instant lastChat = Instant.EPOCH;

    // --- entry points -----------------------------------------------------------------------------------------------

    /** First attempt after the notification committed (Modulith event). */
    void dispatchNotification(long notificationId) {
        for (Delivery delivery : pending("notification_id = :id AND mode = 'INSTANT'", "id", notificationId)) {
            attempt(delivery);
        }
    }

    /** The retry sweep: every instant delivery whose time has come. */
    int dispatchDue() {
        List<Delivery> due = pending("mode = 'INSTANT' AND next_attempt_at <= now()", null, null);
        due.forEach(this::attempt);

        return due.size();
    }

    /** Organ posts: the first attempt for one post. */
    void dispatchOrganPost(long postId) {
        attemptOrganPost(postId);
    }

    /** The retry sweep of organ posts. */
    int dispatchDueOrganPosts() {
        List<Long> due = jdbc.sql("SELECT id FROM notification_organ_posts WHERE status = 'PENDING'"
            + " AND next_attempt_at <= now() ORDER BY id LIMIT " + BATCH).query(Long.class).list();
        due.forEach(this::attemptOrganPost);

        return due.size();
    }

    // --- one delivery -----------------------------------------------------------------------------------------------

    private List<Delivery> pending(String where, @Nullable String param, @Nullable Object value) {
        var statement = jdbc.sql("SELECT id, notification_id, channel, mode, attempts FROM notification_deliveries"
            + " WHERE status = 'PENDING' AND " + where + " ORDER BY id LIMIT " + BATCH);

        if (param != null) {
            statement = statement.param(param, value);
        }

        return statement.query((rs, i) -> new Delivery(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
            rs.getInt(5))).list();
    }

    private void attempt(Delivery delivery) {
        try {
            tx.executeWithoutResult(status -> {
                // claim: another run holding the row means it is being sent
                if (jdbc.sql("SELECT id FROM notification_deliveries WHERE id = :id AND status = 'PENDING'"
                        + " FOR UPDATE SKIP LOCKED").param("id", delivery.id()).query(Long.class).optional().isEmpty()) {
                    return;
                }

                Optional<Subject> subject = subject(delivery.notificationId());

                if (subject.isEmpty()) {
                    finish(delivery, "SKIPPED", "NOTIFICATION_GONE");
                    return;
                }

                run(delivery, subject.get());
            });
        } catch (RuntimeException e) {
            log.warn("notification delivery {} failed unexpectedly: {}", delivery.id(), e.getClass().getSimpleName());
            retryLater(delivery, "INTERNAL_ERROR", properties.chat().maxAttempts());
        }
    }

    private void run(Delivery delivery, Subject subject) {
        boolean chatChannel = delivery.channel().equals("CHAT");

        if (chatChannel ? !properties.chat().enabled() : !properties.mail().enabled()) {
            finish(delivery, "SKIPPED", "CHANNEL_OFF");
            return;
        }

        if (properties.dryRun()) {
            log.info("notification dry-run channel={} kind={} recipient={}", delivery.channel(), subject.kind(),
                subject.memberId());
            finish(delivery, "SKIPPED", "DRY_RUN");
            return;
        }

        if (subject.email() == null) {
            finish(delivery, "SKIPPED", "NO_ADDRESS");
            return;
        }

        if (chatChannel) {
            sendChat(delivery, subject);
        } else {
            sendMail(delivery, subject);
        }
    }

    private void sendChat(Delivery delivery, Subject subject) {
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(WARSAW));

        if (inQuietHours(now.toLocalTime())) {
            // the message waits for the end of the quiet hours; this is not an attempt
            jdbc.sql("UPDATE notification_deliveries SET next_attempt_at = :next WHERE id = :id")
                .param("next", Timestamp.from(endOfQuietHours(now).toInstant())).param("id", delivery.id()).update();
            return;
        }

        String title = NotificationTemplates.title(subject.kind(), subject.params());

        try {
            String space = jdbc.sql("SELECT space_name FROM notification_chat_spaces WHERE member_id = :member")
                .param("member", subject.memberId()).query(String.class).optional().orElse(null);

            if (space == null) {
                space = chat.directSpace(subject.email());
                jdbc.sql("INSERT INTO notification_chat_spaces (member_id, space_name) VALUES (:member, :space)"
                        + " ON CONFLICT (member_id) DO UPDATE SET space_name = EXCLUDED.space_name")
                    .param("member", subject.memberId()).param("space", space).update();
            }

            throttle();

            try {
                chat.sendCard(space, new ChatCard("n" + delivery.notificationId(), title, "Otwórz w Panelu",
                    absolute(subject.link())));
            } catch (CommunityBackendException e) {
                if (e.isGone()) {
                    // the cached direct space is gone (or the app lost access): find it again next time
                    jdbc.sql("DELETE FROM notification_chat_spaces WHERE member_id = :member")
                        .param("member", subject.memberId()).update();
                }

                throw e;
            }

            finish(delivery, "SENT", null);
        } catch (CommunityBackendException e) {
            retryLater(delivery, safeCode(e.code()), properties.chat().maxAttempts());
        }
    }

    private void sendMail(Delivery delivery, Subject subject) {
        String title = NotificationTemplates.title(subject.kind(), subject.params());
        MailDispatch dispatch = mail.sendAfterCommit(NotificationMails.instant(subject.email(), delivery.notificationId(),
            new NotificationMails.Item(title, absolute(subject.link())), settingsUrl()));

        switch (dispatch) {
            case SCHEDULED -> finish(delivery, "SENT", null);
            case DISABLED -> finish(delivery, "SKIPPED", "MAIL_DISABLED");
            case INVALID_RECIPIENT -> finish(delivery, "SKIPPED", "NO_ADDRESS");
            case REFUSED_SENDER -> finish(delivery, "FAILED", "MAIL_REFUSED_SENDER");
            case REFUSED_LIMIT -> retryLater(delivery, "MAIL_LIMIT", properties.mail().maxAttempts());
        }
    }

    // --- digest -----------------------------------------------------------------------------------------------------

    /**
     * The daily digest: from the digest time on, every member with pending digest deliveries created before that moment
     * gets one mail listing them. Called every minute; once a row is SENT it is never picked up again.
     */
    int sendDigests() {
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(WARSAW));
        ZonedDateTime cutoff = now.toLocalDate().atTime(properties.mail().digestAt()).atZone(WARSAW);

        if (now.isBefore(cutoff) || !properties.mail().enabled()) {
            return 0;
        }

        List<Long> members = jdbc.sql("SELECT DISTINCT n.recipient_member_id FROM notification_deliveries d"
                + " JOIN notifications n ON n.id = d.notification_id WHERE d.status = 'PENDING' AND d.mode = 'DIGEST'"
                + " AND d.channel = 'EMAIL' AND d.next_attempt_at <= now() AND d.created_at <= :cutoff ORDER BY 1")
            .param("cutoff", Timestamp.from(cutoff.toInstant())).query(Long.class).list();
        int sent = 0;

        for (Long member : members) {
            try {
                if (Boolean.TRUE.equals(tx.execute(status -> digestFor(member, cutoff.toInstant())))) {
                    sent++;
                }
            } catch (RuntimeException e) {
                log.warn("digest for member {} failed: {}", member, e.getClass().getSimpleName());
            }
        }

        return sent;
    }

    private boolean digestFor(long memberId, Instant cutoff) {
        List<Map<String, Object>> rows = jdbc.sql("SELECT d.id, d.attempts, n.kind, n.params::text AS params, n.link_path"
                + " FROM notification_deliveries d JOIN notifications n ON n.id = d.notification_id"
                + " WHERE n.recipient_member_id = :member AND d.status = 'PENDING' AND d.mode = 'DIGEST'"
                + " AND d.channel = 'EMAIL' AND d.next_attempt_at <= now() AND d.created_at <= :cutoff"
                + " ORDER BY d.id FOR UPDATE OF d SKIP LOCKED")
            .param("member", memberId).param("cutoff", Timestamp.from(cutoff)).query().listOfRows();

        if (rows.isEmpty()) {
            return false;
        }

        List<Long> ids = rows.stream().map(r -> ((Number) r.get("id")).longValue()).toList();
        String email = jdbc.sql("SELECT domain_email FROM members WHERE id = :id AND status::text <> 'REMOVED'")
            .param("id", memberId).query(String.class).optional().orElse(null);

        if (email == null || email.isBlank()) {
            markAll(ids, "SKIPPED", "NO_ADDRESS");
            return false;
        }

        if (properties.dryRun()) {
            log.info("notification digest dry-run recipient={} items={}", memberId, ids.size());
            markAll(ids, "SKIPPED", "DRY_RUN");
            return false;
        }

        List<NotificationMails.Item> items = new ArrayList<>();

        for (Map<String, Object> row : rows) {
            NotificationKind kind = NotificationKind.valueOf((String) row.get("kind"));
            Map<String, String> params = JSON.readValue((String) row.get("params"), new TypeReference<Map<String, String>>() { });
            items.add(new NotificationMails.Item(NotificationTemplates.title(kind, params), absolute((String) row.get("link_path"))));
        }

        String reference = "digest:" + memberId + ":" + LocalDate.now(clock.withZone(WARSAW));
        MailDispatch dispatch = mail.sendAfterCommit(NotificationMails.digest(email, reference, items, settingsUrl()));

        switch (dispatch) {
            case SCHEDULED -> markAll(ids, "SENT", null);
            case DISABLED -> markAll(ids, "SKIPPED", "MAIL_DISABLED");
            case INVALID_RECIPIENT -> markAll(ids, "SKIPPED", "NO_ADDRESS");
            case REFUSED_SENDER -> markAll(ids, "FAILED", "MAIL_REFUSED_SENDER");
            case REFUSED_LIMIT -> {
                // try again after a while, not at once (the whole batch of the member waits together)
                jdbc.sql("UPDATE notification_deliveries SET attempts = attempts + 1, error_code = 'MAIL_LIMIT',"
                        + " next_attempt_at = :next WHERE id IN (:ids)")
                    .param("next", Timestamp.from(clock.instant().plus(NotificationProperties.backoff(rows.size()))))
                    .param("ids", ids).update();
                return false;
            }
        }

        return dispatch == MailDispatch.SCHEDULED;
    }

    private void markAll(List<Long> ids, String status, @Nullable String code) {
        jdbc.sql("UPDATE notification_deliveries SET status = :status, error_code = :code,"
                + " sent_at = CASE WHEN :status = 'SENT' THEN now() END WHERE id IN (:ids)")
            .param("status", status).param("code", code).param("ids", ids).update();
    }

    // --- organ posts ------------------------------------------------------------------------------------------------

    private void attemptOrganPost(long postId) {
        try {
            tx.executeWithoutResult(status -> organPost(postId));
        } catch (RuntimeException e) {
            log.warn("organ post {} failed unexpectedly: {}", postId, e.getClass().getSimpleName());
            retryOrganPost(postId, "INTERNAL_ERROR");
        }
    }

    private void organPost(long postId) {
        Optional<Map<String, Object>> row = jdbc.sql("SELECT body_id, district_id, kind, params::text AS params, link_path,"
                + " attempts FROM notification_organ_posts WHERE id = :id AND status = 'PENDING' FOR UPDATE SKIP LOCKED")
            .param("id", postId).query().listOfRows().stream().findFirst();

        if (row.isEmpty()) {
            return;
        }

        if (!properties.chat().enabled()) {
            finishOrganPost(postId, "SKIPPED", "CHANNEL_OFF");
            return;
        }

        ZonedDateTime now = ZonedDateTime.now(clock.withZone(WARSAW));

        if (inQuietHours(now.toLocalTime())) {
            jdbc.sql("UPDATE notification_organ_posts SET next_attempt_at = :next WHERE id = :id")
                .param("next", Timestamp.from(endOfQuietHours(now).toInstant())).param("id", postId).update();
            return;
        }

        Long bodyId = row.get().get("body_id") == null ? null : ((Number) row.get().get("body_id")).longValue();
        Long districtId = row.get().get("district_id") == null ? null : ((Number) row.get().get("district_id")).longValue();
        List<String> spaces = jdbc.sql("SELECT DISTINCT space_name FROM chat_channel_bindings WHERE purpose = 'ANNOUNCEMENTS'"
                + " AND provider = 'GOOGLE_CHAT' AND state = 'ACTIVE' AND space_name IS NOT NULL AND ("
                + " (owner_kind = 'BODY' AND owner_ref = CAST(:body AS text))"
                + " OR (owner_kind = 'DISTRICT' AND owner_ref = CAST(:district AS text))"
                + " OR (owner_kind = 'BODY' AND owner_ref IN (SELECT CAST(b.id AS text) FROM bodies b"
                + " WHERE b.parent_body_id = :district)))")
            .param("body", bodyId).param("district", districtId).query(String.class).list();

        if (spaces.isEmpty()) {
            finishOrganPost(postId, "SKIPPED", "NO_BINDING");
            return;
        }

        NotificationKind kind = NotificationKind.valueOf((String) row.get().get("kind"));
        Map<String, String> params = JSON.readValue((String) row.get().get("params"), new TypeReference<Map<String, String>>() { });
        String title = NotificationTemplates.title(kind, params);

        if (properties.dryRun()) {
            log.info("organ post dry-run kind={} spaces={}", kind, spaces.size());
            finishOrganPost(postId, "SKIPPED", "DRY_RUN");
            return;
        }

        try {
            for (String space : spaces) {
                throttle();
                chat.createThread(space, title + "\n" + absolute((String) row.get().get("link_path")));
            }

            finishOrganPost(postId, "SENT", null);
        } catch (CommunityBackendException e) {
            retryOrganPost(postId, safeCode(e.code()));
        }
    }

    private void finishOrganPost(long postId, String status, @Nullable String code) {
        jdbc.sql("UPDATE notification_organ_posts SET status = :status, error_code = :code,"
                + " sent_at = CASE WHEN :status = 'SENT' THEN now() END WHERE id = :id")
            .param("status", status).param("code", code).param("id", postId).update();
    }

    private void retryOrganPost(long postId, String code) {
        int attempts = jdbc.sql("SELECT attempts FROM notification_organ_posts WHERE id = :id").param("id", postId)
            .query(Integer.class).optional().orElse(0) + 1;

        if (attempts >= properties.chat().maxAttempts()) {
            jdbc.sql("UPDATE notification_organ_posts SET status = 'FAILED', attempts = :attempts, error_code = :code WHERE id = :id")
                .param("attempts", attempts).param("code", code).param("id", postId).update();
            return;
        }

        jdbc.sql("UPDATE notification_organ_posts SET attempts = :attempts, error_code = :code, next_attempt_at = :next"
                + " WHERE id = :id AND status = 'PENDING'")
            .param("attempts", attempts).param("code", code)
            .param("next", Timestamp.from(clock.instant().plus(NotificationProperties.backoff(attempts))))
            .param("id", postId).update();
    }

    // --- shared -----------------------------------------------------------------------------------------------------

    private Optional<Subject> subject(long notificationId) {
        return jdbc.sql("SELECT n.recipient_member_id, n.kind, n.params::text AS params, n.link_path, m.domain_email"
                + " FROM notifications n JOIN members m ON m.id = n.recipient_member_id"
                + " WHERE n.id = :id AND m.status::text <> 'REMOVED'")
            .param("id", notificationId)
            .query((rs, i) -> new Subject(rs.getLong("recipient_member_id"), NotificationKind.valueOf(rs.getString("kind")),
                JSON.readValue(rs.getString("params"), new TypeReference<LinkedHashMap<String, String>>() { }),
                rs.getString("link_path"), blankToNull(rs.getString("domain_email"))))
            .optional();
    }

    private void finish(Delivery delivery, String status, @Nullable String code) {
        jdbc.sql("UPDATE notification_deliveries SET status = :status, error_code = :code, attempts = attempts + :tried,"
                + " sent_at = CASE WHEN :status = 'SENT' THEN now() END WHERE id = :id")
            .param("status", status).param("code", code).param("tried", status.equals("SENT") ? 1 : 0)
            .param("id", delivery.id()).update();
    }

    private void retryLater(Delivery delivery, String code, int maxAttempts) {
        int attempts = delivery.attempts() + 1;

        if (attempts >= maxAttempts) {
            jdbc.sql("UPDATE notification_deliveries SET status = 'FAILED', attempts = :attempts, error_code = :code WHERE id = :id")
                .param("attempts", attempts).param("code", code).param("id", delivery.id()).update();
            return;
        }

        jdbc.sql("UPDATE notification_deliveries SET attempts = :attempts, error_code = :code, next_attempt_at = :next"
                + " WHERE id = :id AND status = 'PENDING'")
            .param("attempts", attempts).param("code", code)
            .param("next", Timestamp.from(clock.instant().plus(NotificationProperties.backoff(attempts))))
            .param("id", delivery.id()).update();
    }

    /** Chat is silent from {@code quietFrom} to {@code quietTo}; the window crosses midnight when from > to. */
    boolean inQuietHours(LocalTime time) {
        LocalTime from = properties.chat().quietFrom();
        LocalTime to = properties.chat().quietTo();

        if (from.equals(to)) {
            return false;
        }

        return from.isBefore(to) ? !time.isBefore(from) && time.isBefore(to) : !time.isBefore(from) || time.isBefore(to);
    }

    ZonedDateTime endOfQuietHours(ZonedDateTime now) {
        ZonedDateTime end = now.toLocalDate().atTime(properties.chat().quietTo()).atZone(WARSAW);

        return end.isAfter(now) ? end : end.plusDays(1);
    }

    /** At least {@code chat.minInterval} between two Chat messages (the API limit per space is about one per second). */
    private synchronized void throttle() {
        Duration wait = Duration.between(clock.instant(), lastChat.plus(properties.chat().minInterval()));

        if (!wait.isNegative() && !wait.isZero()) {
            try {
                Thread.sleep(wait.toMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        lastChat = clock.instant();
    }

    private String absolute(String path) {
        return properties.panelBaseUrl().replaceAll("/+$", "") + path;
    }

    private String settingsUrl() {
        return absolute("/powiadomienia/ustawienia");
    }

    private static String safeCode(@Nullable String code) {
        return code != null && CODE.matcher(code).matches() ? code : "CHAT_ERROR";
    }

    private static @Nullable String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
