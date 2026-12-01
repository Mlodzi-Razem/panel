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

/**
 * The only way the rest of the Panel tells members about something. It joins the caller's transaction (the notification
 * commits or rolls back with the event) and never fails it for a delivery reason: the outward channels are sent after
 * commit, through the Spring Modulith event registry, and retried with a growing delay.
 */
public interface NotificationPublisher {
    /**
     * Resolves the audience now, writes one notification per recipient (skipping those already told within the dedup
     * period) and schedules the outward deliveries the recipients' preferences ask for.
     *
     * @return the number of notifications created
     * @throws IllegalArgumentException when a parameter is not one the kind's template names, or is not plain
     *                                  non-personal text
     */
    int publish(NotificationRequest request);

    /**
     * Queues the event for the Chat space bound to the organ (nothing happens while the Chat channel is off), once per
     * organ, kind and object per day.
     *
     * @return 1 when queued, 0 when the channel is off or the event was already queued today
     */
    int postToOrganSpace(OrganPost post);
}
