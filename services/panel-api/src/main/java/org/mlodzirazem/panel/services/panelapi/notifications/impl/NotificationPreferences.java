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
import org.mlodzirazem.panel.services.panelapi.notifications.DeliveryMode;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationCategory;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationChannel;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

/** Reads the member's choices over the defaults of the categories. A missing row means the default. */
@Component
@RequiredArgsConstructor
class NotificationPreferences {
    private final JdbcClient jdbc;

    /** The effective mode per channel for one category. The panel channel of a mandatory category is always on. */
    Map<NotificationChannel, DeliveryMode> effective(long memberId, NotificationCategory category) {
        Map<NotificationChannel, DeliveryMode> modes = defaults(category);

        jdbc.sql("SELECT channel, mode FROM notification_preferences WHERE member_id = :member AND category = :category")
            .param("member", memberId).param("category", category.name())
            .query((rs, i) -> Map.entry(NotificationChannel.valueOf(rs.getString(1)), DeliveryMode.valueOf(rs.getString(2))))
            .list()
            .forEach(choice -> modes.put(choice.getKey(), choice.getValue()));

        if (category.mandatory()) {
            modes.put(NotificationChannel.PANEL, DeliveryMode.INSTANT);
        }

        return modes;
    }

    static Map<NotificationChannel, DeliveryMode> defaults(NotificationCategory category) {
        Map<NotificationChannel, DeliveryMode> modes = new EnumMap<>(NotificationChannel.class);

        for (NotificationChannel channel : NotificationChannel.values()) {
            modes.put(channel, category.defaultMode(channel));
        }

        return modes;
    }
}
