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
import org.mlodzirazem.panel.services.panelapi.fees.ArrearsService;
import org.mlodzirazem.panel.services.panelapi.fees.DistrictScope;
import org.mlodzirazem.panel.services.panelapi.fees.MemberArrears;
import org.mlodzirazem.panel.services.panelapi.notifications.Audience;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationKind;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationProperties;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationPublisher;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationRequest;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.IsoFields;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Notifications that come from state rather than from an event: the nightly retention, the errors of the Google
 * synchronisation of organs (to ORGANS_ADMIN) and the fees (a booked payment, arrears, the weekly district summary for
 * the ZO). Each run is idempotent through the dedup key of the notification, so a restart or a second node does no
 * harm. Nothing throws out of a run.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class NotificationJobs {
    private static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");
    private static final Pattern CODE = Pattern.compile("[A-Z0-9_]{1,64}");

    private final JdbcClient jdbc;
    private final NotificationPublisher notifications;
    private final ArrearsService arrears;
    private final NotificationProperties properties;
    private final Clock clock;

    @Scheduled(cron = "0 10 3 * * *", zone = "Europe/Warsaw")
    void retentionRun() {
        try {
            purgeOld();
        } catch (RuntimeException e) {
            log.error("notification retention failed: {}", e.getClass().getSimpleName());
        }
    }

    /** Deletes notifications (and, by cascade, their deliveries) older than the retention period. */
    int purgeOld() {
        int deleted = jdbc.sql("DELETE FROM notifications WHERE created_at < :limit")
            .param("limit", java.sql.Timestamp.from(clock.instant().minus(properties.retentionDays(), java.time.temporal.ChronoUnit.DAYS)))
            .update();

        log.info("notification retention removed={} olderThanDays={}", deleted, properties.retentionDays());

        return deleted;
    }

    @Scheduled(cron = "0 */15 * * * *", zone = "Europe/Warsaw")
    void syncErrorsRun() {
        try {
            notifySyncErrors();
        } catch (RuntimeException e) {
            log.warn("sync error notifications failed: {}", e.getClass().getSimpleName());
        }
    }

    /** One notification per organ in ERROR and per administrator per day. */
    int notifySyncErrors() {
        int created = 0;

        List<Map<String, Object>> rows = jdbc.sql("SELECT s.body_id, s.error_code, b.name FROM body_sync_status s"
            + " JOIN bodies b ON b.id = s.body_id WHERE s.state = 'ERROR'").query().listOfRows();

        for (Map<String, Object> row : rows) {
            long bodyId = ((Number) row.get("body_id")).longValue();
            String code = row.get("error_code") instanceof String c && CODE.matcher(c).matches() ? c : "ERROR";
            String organ = ((String) row.get("name")).replaceAll("[<>@\\p{Cntrl}]", " ").strip();

            created += notifications.publish(new NotificationRequest(NotificationKind.SYNC_ERROR,
                new Audience.WithPermission(PermissionType.ORGANS_ADMIN, null), bodyId,
                Map.of("organ", organ.isEmpty() ? "organ" : organ, "code", code)));
        }

        return created;
    }

    @Scheduled(cron = "0 5 * * * *", zone = "Europe/Warsaw")
    void paymentsRun() {
        try {
            notifyBookedPayments();
        } catch (RuntimeException e) {
            log.warn("payment notifications failed: {}", e.getClass().getSimpleName());
        }
    }

    /** A booked payment of the last two days is announced to its member once (the payment id is the dedup object). */
    int notifyBookedPayments() {
        int created = 0;

        List<Map<String, Object>> rows = jdbc.sql("SELECT id, member_id FROM fee_payments WHERE reversed_at IS NULL"
            + " AND created_at > :since ORDER BY id").param("since",
            java.sql.Timestamp.from(clock.instant().minus(2, java.time.temporal.ChronoUnit.DAYS))).query().listOfRows();

        for (Map<String, Object> row : rows) {
            long paymentId = ((Number) row.get("id")).longValue();

            created += notifications.publish(new NotificationRequest(NotificationKind.FEE_PAYMENT_BOOKED,
                new Audience.OfMember(((Number) row.get("member_id")).longValue()), paymentId, Map.of(), "ONCE"));
        }

        return created;
    }

    @Scheduled(cron = "0 0 8 * * *", zone = "Europe/Warsaw")
    void arrearsRun() {
        try {
            notifyArrears();
        } catch (RuntimeException e) {
            log.warn("arrears notifications failed: {}", e.getClass().getSimpleName());
        }
    }

    /** A member in arrears is told once a month (the month is the dedup period). */
    int notifyArrears() {
        String month = YearMonth.now(clock.withZone(WARSAW)).toString();
        int created = 0;

        for (MemberArrears member : arrears.longerThan(0, DistrictScope.all())) {
            created += notifications.publish(new NotificationRequest(NotificationKind.FEE_ARREARS,
                new Audience.OfMember(member.memberId()), member.memberId(), Map.of(), month));
        }

        return created;
    }

    @Scheduled(cron = "0 0 8 * * MON", zone = "Europe/Warsaw")
    void weeklySummaryRun() {
        if (!properties.summary().enabled()) {
            return;
        }

        try {
            weeklyDistrictSummary();
        } catch (RuntimeException e) {
            log.warn("district fee summary failed: {}", e.getClass().getSimpleName());
        }
    }

    /** Monday: the number of members in arrears per district, to those who may read the fees of that district. */
    int weeklyDistrictSummary() {
        LocalDate today = LocalDate.now(clock.withZone(WARSAW));
        String week = today.get(IsoFields.WEEK_BASED_YEAR) + "-W" + today.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        Map<Long, Integer> perDistrict = new HashMap<>();

        for (MemberArrears member : arrears.longerThan(0, DistrictScope.all())) {
            if (member.districtId() != null) {
                perDistrict.merge(member.districtId(), 1, Integer::sum);
            }
        }

        int created = 0;

        for (Map.Entry<Long, Integer> entry : perDistrict.entrySet()) {
            String name = jdbc.sql("SELECT name FROM bodies WHERE id = :id").param("id", entry.getKey())
                .query(String.class).optional().orElse("okręg").replaceAll("[<>@\\p{Cntrl}]", " ").strip();

            created += notifications.publish(new NotificationRequest(NotificationKind.FEE_DISTRICT_SUMMARY,
                Audience.WithPermission.districtBoard(PermissionType.FEES_READ, entry.getKey()), entry.getKey(),
                Map.of("organ", name, "count", Integer.toString(entry.getValue())), week));
        }

        return created;
    }
}
