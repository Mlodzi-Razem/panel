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
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.notifications.CategoryPreference;
import org.mlodzirazem.panel.services.panelapi.notifications.DeliveryMode;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationCategory;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationCenter;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationChannel;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationKind;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationPage;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationProperties;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationView;
import org.mlodzirazem.panel.services.panelapi.notifications.PreferenceChange;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional
class DefaultNotificationCenter implements NotificationCenter {
    static final int MAX_PAGE_SIZE = 100;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final JdbcClient jdbc;
    private final NotificationPreferences preferences;
    private final NotificationProperties properties;

    @Override
    @Transactional(readOnly = true)
    public NotificationPage list(long memberId, int page, int size, boolean unreadOnly, NotificationCategory category) {
        int safeSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        int safePage = Math.max(0, page);
        String filter = (unreadOnly ? " AND read_at IS NULL" : "") + (category != null ? " AND category = :category" : "");

        long total = jdbc.sql("SELECT count(*) FROM notifications WHERE recipient_member_id = :member" + filter)
            .param("member", memberId).param("category", category != null ? category.name() : null)
            .query(Long.class).single();

        List<NotificationView> items = jdbc.sql("SELECT id, kind, params::text, link_path, created_at, read_at FROM notifications"
                + " WHERE recipient_member_id = :member" + filter + " ORDER BY id DESC LIMIT :limit OFFSET :offset")
            .param("member", memberId).param("category", category != null ? category.name() : null)
            .param("limit", safeSize).param("offset", (long) safePage * safeSize)
            .query((rs, i) -> {
                NotificationKind kind = NotificationKind.valueOf(rs.getString("kind"));
                Map<String, String> params = JSON.readValue(rs.getString(3), new TypeReference<Map<String, String>>() { });

                return new NotificationView(rs.getLong("id"), kind.category(), kind.category().label(), kind,
                    NotificationTemplates.title(kind, params), rs.getString("link_path"),
                    rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("read_at") != null);
            }).list();

        return new NotificationPage(items, safePage, safeSize, total, (int) ((total + safeSize - 1) / safeSize),
            unreadCount(memberId));
    }

    @Override
    @Transactional(readOnly = true)
    public long unreadCount(long memberId) {
        return jdbc.sql("SELECT count(*) FROM notifications WHERE recipient_member_id = :member AND read_at IS NULL")
            .param("member", memberId).query(Long.class).single();
    }

    @Override
    public void markRead(long memberId, long notificationId) {
        boolean own = jdbc.sql("SELECT count(*) FROM notifications WHERE id = :id AND recipient_member_id = :member")
            .param("id", notificationId).param("member", memberId).query(Long.class).single() > 0;

        if (!own) {
            throw new NotFoundException("Notification", notificationId);
        }

        jdbc.sql("UPDATE notifications SET read_at = now() WHERE id = :id AND read_at IS NULL")
            .param("id", notificationId).update();
    }

    @Override
    public int markAllRead(long memberId) {
        return jdbc.sql("UPDATE notifications SET read_at = now() WHERE recipient_member_id = :member AND read_at IS NULL")
            .param("member", memberId).update();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CategoryPreference> preferences(long memberId) {
        return java.util.Arrays.stream(NotificationCategory.values())
            .map(category -> new CategoryPreference(category, category.label(), category.mandatory(),
                preferences.effective(memberId, category)))
            .toList();
    }

    @Override
    public List<CategoryPreference> savePreferences(long memberId, List<PreferenceChange> changes) {
        for (PreferenceChange change : changes) {
            if (change.mode() == DeliveryMode.DIGEST && change.channel() != NotificationChannel.EMAIL) {
                throw new RuleViolationException("DIGEST_EMAIL_ONLY", "The digest exists for e-mail only");
            }

            if (change.category().mandatory() && change.channel() == NotificationChannel.PANEL
                && change.mode() == DeliveryMode.OFF) {
                throw new RuleViolationException("MANDATORY_CATEGORY",
                    "The panel channel of a mandatory category cannot be switched off");
            }
        }

        for (PreferenceChange change : changes) {
            jdbc.sql("INSERT INTO notification_preferences (member_id, category, channel, mode) VALUES (:member, :category,"
                    + " :channel, :mode) ON CONFLICT (member_id, category, channel) DO UPDATE SET mode = EXCLUDED.mode,"
                    + " updated_at = now()")
                .param("member", memberId).param("category", change.category().name())
                .param("channel", change.channel().name()).param("mode", change.mode().name()).update();
        }

        return preferences(memberId);
    }

    @Override
    public Map<NotificationChannel, Boolean> availableChannels() {
        Map<NotificationChannel, Boolean> channels = new EnumMap<>(NotificationChannel.class);
        channels.put(NotificationChannel.PANEL, true);
        channels.put(NotificationChannel.CHAT, properties.chat().enabled());
        channels.put(NotificationChannel.EMAIL, properties.mail().enabled());

        return channels;
    }
}
