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
import org.mlodzirazem.panel.services.panelapi.notifications.DeliveryMode;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationChannel;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationCreated;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationKind;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationProperties;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationPublisher;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationRequest;
import org.mlodzirazem.panel.services.panelapi.notifications.OrganPost;
import org.mlodzirazem.panel.services.panelapi.notifications.OrganPostCreated;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Writes the notifications of one event: audience resolved now, parameters validated, one row per recipient (the
 * UNIQUE {@code dedup_key} skips a recipient already told within the period), and the outward deliveries the
 * recipient's preferences ask for. A member who switched the panel channel of an optional category off is not told in
 * that category at all. Joins the caller's transaction.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(NotificationProperties.class)
class DefaultNotificationPublisher implements NotificationPublisher {
    private static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcClient jdbc;
    private final AudienceResolver audiences;
    private final NotificationPreferences preferences;
    private final ApplicationEventPublisher events;
    private final NotificationProperties properties;
    private final Clock clock;

    @Override
    @Transactional
    public int publish(NotificationRequest request) {
        NotificationKind kind = request.kind();
        NotificationTemplates.validate(kind, request.params());

        String period = request.dedupPeriod() != null ? request.dedupPeriod() : LocalDate.now(clock.withZone(WARSAW)).toString();
        String params = JSON.writeValueAsString(new TreeMap<>(request.params()));
        String link = NotificationTemplates.link(kind, request.objectId());
        int created = 0;

        for (long recipient : audiences.resolve(request.audience())) {
            Map<NotificationChannel, DeliveryMode> modes = preferences.effective(recipient, kind.category());

            if (modes.get(NotificationChannel.PANEL) == DeliveryMode.OFF) {
                continue;
            }

            String dedupKey = recipient + "|" + kind.name() + "|" + kind.objectType() + "|" + request.objectId()
                + "|" + period;

            Optional<Long> id = jdbc.sql("INSERT INTO notifications (recipient_member_id, category, kind, object_type, object_id,"
                    + " template_key, params, link_path, dedup_key) VALUES (:recipient, :category, :kind, :objectType,"
                    + " :objectId, :templateKey, CAST(:params AS jsonb), :link, :dedup)"
                    + " ON CONFLICT (dedup_key) DO NOTHING RETURNING id")
                .param("recipient", recipient).param("category", kind.category().name()).param("kind", kind.name())
                .param("objectType", kind.objectType()).param("objectId", request.objectId())
                .param("templateKey", kind.templateKey()).param("params", params).param("link", link)
                .param("dedup", dedupKey)
                .query(Long.class).optional();

            if (id.isEmpty()) {
                continue;
            }

            created++;

            if (scheduleDeliveries(id.get(), modes)) {
                events.publishEvent(new NotificationCreated(id.get()));
            }
        }

        log.debug("notification kind={} recipients created={}", kind, created);

        return created;
    }

    @Override
    @Transactional
    public int postToOrganSpace(OrganPost post) {
        NotificationKind kind = post.kind();
        NotificationTemplates.validate(kind, post.params());

        if (!properties.chat().enabled()) {
            return 0;
        }

        String dedupKey = "organ|" + post.bodyId() + "|" + post.districtId() + "|" + kind.name() + "|" + post.objectId()
            + "|" + LocalDate.now(clock.withZone(WARSAW));

        Optional<Long> id = jdbc.sql("INSERT INTO notification_organ_posts (body_id, district_id, kind, object_id, params,"
                + " link_path, dedup_key) VALUES (:body, :district, :kind, :objectId, CAST(:params AS jsonb), :link, :dedup)"
                + " ON CONFLICT (dedup_key) DO NOTHING RETURNING id")
            .param("body", post.bodyId()).param("district", post.districtId()).param("kind", kind.name())
            .param("objectId", post.objectId()).param("params", JSON.writeValueAsString(new TreeMap<>(post.params())))
            .param("link", NotificationTemplates.link(kind, post.objectId())).param("dedup", dedupKey)
            .query(Long.class).optional();

        id.ifPresent(value -> events.publishEvent(new OrganPostCreated(value)));

        return id.isPresent() ? 1 : 0;
    }

    /** Returns whether something is to be sent at once (the Modulith event then starts the first attempt). */
    private boolean scheduleDeliveries(long notificationId, Map<NotificationChannel, DeliveryMode> modes) {
        boolean instant = false;

        for (NotificationChannel channel : List.of(NotificationChannel.CHAT, NotificationChannel.EMAIL)) {
            DeliveryMode mode = modes.get(channel);
            boolean enabled = channel == NotificationChannel.CHAT ? properties.chat().enabled() : properties.mail().enabled();

            if (mode == DeliveryMode.OFF || !enabled) {
                continue;
            }

            jdbc.sql("INSERT INTO notification_deliveries (notification_id, channel, mode) VALUES (:id, :channel, :mode)"
                    + " ON CONFLICT (notification_id, channel) DO NOTHING")
                .param("id", notificationId).param("channel", channel.name()).param("mode", mode.name()).update();
            instant |= mode == DeliveryMode.INSTANT;
        }

        return instant;
    }
}
