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

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

/**
 * The Panel's side of the group reconciliation: for every body that has a group address, the domain addresses of the
 * members holding an active mandate on {@code today}. Addresses are lower-case; a body without active mandates maps to
 * an empty set (its group must end up empty).
 */
public interface GroupMembershipSource {
    Map<String, Set<String>> desiredMembership(LocalDate today);
}
