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

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionScope;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;

/** One cell of the permission matrix: the function holds the permission in the scope (0.0.39). */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "body_function_grants")
@IdClass(TBodyFunctionPermission.Key.class)
public class TBodyFunctionPermission {
    public record Key(long memberTypeId, PermissionType permission) implements java.io.Serializable {
        public Key() {
            this(0, null);
        }
    }

    @Id
    @Column(name = "member_type_id", nullable = false)
    private long memberTypeId;

    @Id
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "permission_type", nullable = false, columnDefinition = "permission_type")
    private PermissionType permission;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "scope", nullable = false, columnDefinition = "permission_scope")
    private PermissionScope scope;

    public TBodyFunctionPermission(long memberTypeId, PermissionType permission, PermissionScope scope) {
        this.memberTypeId = memberTypeId;
        this.permission = permission;
        this.scope = scope;
    }
}
