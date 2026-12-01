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

import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * One event to tell about. {@code params} carries only what the kind's template names (see {@link NotificationKind});
 * {@code dedupPeriod} is the period within which the same (recipient, kind, object) is told once: null means the
 * current day, a source may pass another one (a month, a week) or a constant.
 */
public record NotificationRequest(
    NotificationKind kind,
    Audience audience,
    @Nullable Long objectId,
    Map<String, String> params,
    @Nullable String dedupPeriod
) {
    public NotificationRequest {
        params = Map.copyOf(params);
    }

    public NotificationRequest(NotificationKind kind, Audience audience, @Nullable Long objectId,
                               Map<String, String> params) {
        this(kind, audience, objectId, params, null);
    }
}
