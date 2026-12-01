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
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;

import java.util.Set;

/**
 * Who a notification is for, as a rule that is evaluated when the event happens, never a stored list: the permissions
 * and mandates of that moment decide (so a ZO member is told about the district of the own organ only).
 */
public sealed interface Audience {
    /** One member (the subject of a mandate, the owner of a payment). */
    record OfMember(long memberId) implements Audience {
    }

    /**
     * Members whose current mandates grant the permission where it applies to the district: a LOCAL grant in that
     * district or, unless {@code localOnly}, a GLOBAL one. With a null district only GLOBAL grants count (the national
     * bodies). Members whose competences are suspended and removed members hold nothing, so they are not told.
     */
    record WithPermission(PermissionType permission, @Nullable Long districtId, boolean localOnly) implements Audience {
        public WithPermission(PermissionType permission, @Nullable Long districtId) {
            this(permission, districtId, false);
        }

        /** The board of one district: only those whose own mandate in that district grants the permission. */
        public static WithPermission districtBoard(PermissionType permission, long districtId) {
            return new WithPermission(permission, districtId, true);
        }
    }

    /** Members holding a current mandate in the organ (minus {@code excluded}). */
    record BodyMembers(long bodyId, Set<Long> excluded) implements Audience {
        public BodyMembers(long bodyId) {
            this(bodyId, Set.of());
        }
    }

    /** Every member who is not removed (announcements). */
    record AllMembers() implements Audience {
    }
}
