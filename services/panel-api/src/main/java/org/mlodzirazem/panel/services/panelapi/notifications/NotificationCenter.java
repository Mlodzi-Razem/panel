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

/** What a signed-in member does with their own notifications: read, mark as read, choose the channels. */
public interface NotificationCenter {
    NotificationPage list(long memberId, int page, int size, boolean unreadOnly);

    long unreadCount(long memberId);

    /** @throws org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException when it is not the member's own */
    void markRead(long memberId, long notificationId);

    int markAllRead(long memberId);

    List<CategoryPreference> preferences(long memberId);

    /**
     * Saves the choices. The panel channel of a mandatory category cannot be switched off, and DIGEST exists for
     * e-mail only (both: {@code RuleViolationException}).
     */
    List<CategoryPreference> savePreferences(long memberId, List<PreferenceChange> changes);

    /** Which outward channels are switched on in this deployment, so that the screen can say so. */
    Map<NotificationChannel, Boolean> availableChannels();
}
