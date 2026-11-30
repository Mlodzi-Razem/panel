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

package org.mlodzirazem.panel.services.panelapi.bodysync;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * What a person holding one function in one organ gets, so the page can say it before the change is saved.
 * Permissions are codes with the scope they apply in (BODY: this organ, LOCAL: the district of the organ, GLOBAL: all).
 */
public record AccessPreview(
    String functionName,
    @Nullable String mainGroup,
    List<LinkedResource> linkedResources,
    List<ChatSpace> chatSpaces,
    List<PermissionLine> permissions,
    String syncMode
) {
    public record ChatSpace(String displayName, String provider) {
    }

    public record PermissionLine(String permission, String scope) {
    }
}
