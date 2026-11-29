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

package org.mlodzirazem.panel.services.panelapi.directory.google;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * A Directory user reduced to what the Panel needs; held in memory for one operation, never stored. {@code id} equals
 * the OpenID {@code sub} of the same account.
 *
 * @param id              Directory user id (= Google {@code sub})
 * @param primaryEmail    primary address
 * @param suspended       account suspended
 * @param memberNumber    the {@code organization} external id: the six-digit member number, if set
 * @param otherExternalIds external ids of other types and organization ids beyond the first, kept when the number is written
 * @param aliases         alias addresses
 */
public record GoogleUser(
    String id,
    String primaryEmail,
    boolean suspended,
    @Nullable String memberNumber,
    List<ExternalId> otherExternalIds,
    List<String> aliases
) {
    /** One Directory {@code externalIds} entry. */
    public record ExternalId(String type, String value) {
    }

    @Override
    public String toString() {
        return "GoogleUser[redacted]";
    }
}
