/*
 * Copyright (C) 2025 Stowarzyszenie Młodzi Razem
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

package org.mlodzirazem.panel.services.panelapi.api.v1.me;

import org.mlodzirazem.panel.services.panelapi.api.v1.members.MemberDetailResponse;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;

import java.util.List;

public record MeResponse(
    boolean linked,
    MemberDetailResponse member,
    Permissions permissions,
    boolean canSeeMembers,
    boolean canManageBodies,
    boolean pendingChangeRequest
) {
    public record Permissions(
        List<PermissionType> global,
        List<DistrictPermissions> perDistrict,
        List<BodyPermissions> perBody
    ) {
    }

    public record BodyPermissions(long bodyId, List<PermissionType> permissions) {
    }

    public record DistrictPermissions(long districtId, String districtName, List<PermissionType> permissions) {
    }

    public record Unlinked(boolean linked) {
    }
}
