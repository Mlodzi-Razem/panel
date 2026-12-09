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

package org.mlodzirazem.panel.services.panelapi.notifications;

import java.util.List;
import java.util.Map;

public interface NotificationCenter {
    default NotificationPage list(long memberId, int page, int size, boolean unreadOnly) {
        return list(memberId, page, size, unreadOnly, null);
    }

    NotificationPage list(long memberId, int page, int size, boolean unreadOnly, NotificationCategory category);

    long unreadCount(long memberId);

    void markRead(long memberId, long notificationId);

    int markAllRead(long memberId);

    List<CategoryPreference> preferences(long memberId);

    List<CategoryPreference> savePreferences(long memberId, List<PreferenceChange> changes);

    Map<NotificationChannel, Boolean> availableChannels();
}
