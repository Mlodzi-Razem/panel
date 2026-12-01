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
 * An event of an organ for the Chat space bound to it (the binding with purpose ANNOUNCEMENTS), next to the
 * notifications of its members. The space is found by the organ, or by the district (its board's space too). Same rules
 * as a notification: the kind's template and parameters only, a title and a link, no personal data.
 */
public record OrganPost(
    NotificationKind kind,
    @Nullable Long bodyId,
    @Nullable Long districtId,
    @Nullable Long objectId,
    Map<String, String> params
) {
    public OrganPost {
        if (bodyId == null && districtId == null) {
            throw new IllegalArgumentException("An organ post needs an organ or a district");
        }

        params = Map.copyOf(params);
    }

    public static OrganPost ofBody(NotificationKind kind, long bodyId, @Nullable Long objectId, Map<String, String> params) {
        return new OrganPost(kind, bodyId, null, objectId, params);
    }

    public static OrganPost ofDistrict(NotificationKind kind, long districtId, @Nullable Long objectId,
                                       Map<String, String> params) {
        return new OrganPost(kind, null, districtId, objectId, params);
    }
}
