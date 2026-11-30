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

package org.mlodzirazem.panel.services.panelapi.members;

import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionScope;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The catalogue of permissions from {@code permissions.yml}: names, descriptions, shortcuts, groups and the scopes a
 * permission may be granted in. Checked against the Java and PostgreSQL enums at start-up.
 */
public interface PermissionCatalog {
    List<Group> groups();

    List<Definition> all();

    Optional<Definition> find(PermissionType permission);

    /** Whether the permission may be granted to a function in the scope; false for permissions not in the catalogue. */
    default boolean allows(PermissionType permission, PermissionScope scope) {
        return find(permission).map(d -> d.scopes().contains(scope)).orElse(false);
    }

    record Text(String pl, String en) {
    }

    record Group(String code, Text name) {
    }

    record Definition(
        PermissionType code,
        String shortCode,
        String groupCode,
        Text name,
        Text description,
        Set<PermissionScope> scopes,
        boolean sensitive
    ) {
    }
}
