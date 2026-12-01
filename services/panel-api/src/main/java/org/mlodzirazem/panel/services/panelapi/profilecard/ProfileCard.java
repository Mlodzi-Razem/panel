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

package org.mlodzirazem.panel.services.panelapi.profilecard;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.List;

/**
 * The business card of a member as the API shows it. By design it has no phone number and no private address; the
 * photo is the Google profile picture (when the directory is on).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProfileCard(
    long memberId,
    String displayName,
    @Nullable String pronouns,
    @Nullable String memberNumber,
    @Nullable String email,
    @Nullable District district,
    @Nullable Office office,
    List<Function> functions,
    String title,
    @Nullable String photoUrl
) {
    public record District(long id, String name) {
    }

    /** The office mirrored in Google as a building; one per district, no address. */
    public record Office(String buildingId, String name) {
    }

    public record Function(long bodyId, String bodyName, String functionName, LocalDate validFrom, @Nullable LocalDate validTo) {
    }
}
