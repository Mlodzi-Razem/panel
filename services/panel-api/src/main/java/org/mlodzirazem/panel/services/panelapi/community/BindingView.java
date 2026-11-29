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

package org.mlodzirazem.panel.services.panelapi.community;

import org.jspecify.annotations.Nullable;

import java.time.ZonedDateTime;

/** A binding of a Panel owner to a Chat space (or to the Panel's own store) as the admin list shows it. */
public record BindingView(
    long id,
    String ownerKind,
    String ownerRef,
    String purpose,
    String provider,
    @Nullable String spaceName,
    @Nullable String displayName,
    @Nullable String membershipGroup,
    @Nullable String driveFolderUrl,
    String state,
    @Nullable ZonedDateTime missingSince,
    @Nullable ZonedDateTime lastSeenAt,
    @Nullable String lastErrorCode,
    @Nullable String spaceUrl
) {
}
