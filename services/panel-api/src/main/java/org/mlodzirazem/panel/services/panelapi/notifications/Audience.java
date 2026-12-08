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

public sealed interface Audience {
    record OfMember(long memberId) implements Audience {
    }

    record WithPermission(PermissionType permission, @Nullable Long districtId, boolean localOnly) implements Audience {
        public WithPermission(PermissionType permission, @Nullable Long districtId) {
            this(permission, districtId, false);
        }

        public static WithPermission districtBoard(PermissionType permission, long districtId) {
            return new WithPermission(permission, districtId, true);
        }
    }

    record BodyMembers(long bodyId, Set<Long> excluded) implements Audience {
        public BodyMembers(long bodyId) {
            this(bodyId, Set.of());
        }
    }

    record Members(Set<Long> memberIds) implements Audience {
        public Members {
            memberIds = Set.copyOf(memberIds);
        }
    }

    record AllMembers() implements Audience {
    }
}
