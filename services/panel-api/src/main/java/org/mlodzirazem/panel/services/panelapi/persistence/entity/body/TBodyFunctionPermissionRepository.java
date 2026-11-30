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

package org.mlodzirazem.panel.services.panelapi.persistence.entity.body;

import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionScope;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface TBodyFunctionPermissionRepository extends JpaRepository<TBodyFunctionPermission, TBodyFunctionPermission.Key> {
    List<TBodyFunctionPermission> findByMemberTypeId(long memberTypeId);

    List<TBodyFunctionPermission> findByMemberTypeIdIn(Collection<Long> memberTypeIds);

    @Query("select case when count(p) > 0 then true else false end from TBodyFunctionPermission p"
        + " where p.memberTypeId = :memberTypeId and p.permission = :permission and p.scope = :scope")
    boolean holds(
        @Param("memberTypeId") long memberTypeId,
        @Param("permission") PermissionType permission,
        @Param("scope") PermissionScope scope
    );
}
