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

/**
 * Connect a Panel owner to an existing space. {@code ownerKind}: COMMUNITY (ref = community code, e.g. KAWIARNIA),
 * BODY / DISTRICT (ref = id) or GROUP (ref = group code); {@code provider}: GOOGLE_CHAT (needs {@code spaceName},
 * the immutable {@code spaces/...} name) or PANEL_NATIVE.
 */
public record NewBinding(
    @Nullable String ownerKind,
    @Nullable String ownerRef,
    @Nullable String purpose,
    @Nullable String provider,
    @Nullable String spaceName,
    @Nullable String membershipGroup,
    @Nullable String driveFolderUrl
) {
}
