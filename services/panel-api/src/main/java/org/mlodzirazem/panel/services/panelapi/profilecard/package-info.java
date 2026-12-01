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

/**
 * The member's business card: the functions held today, the district and the office, computed from the register and
 * mirrored into the Google directory (job title, department, office) after every change of a mandate or district. The
 * Panel is the source of truth. The card never carries a phone number or the private address.
 */
@NullMarked
@ApplicationModule(
    displayName = "Business card",
    allowedDependencies = {"persistence::*", "audit", "bodies", "members", "directory::sync", "core::error"}
)
package org.mlodzirazem.panel.services.panelapi.profilecard;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.ApplicationModule;
