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
 * What follows from a change in the composition of an organ: the resources linked to the organ (extra Google groups,
 * shared mailboxes, Drive folders), the synchronisation of its Google groups after every change of its mandates, the
 * status of that synchronisation and the "what will happen" preview shown before a function is granted or ended.
 */
@NullMarked
@ApplicationModule(
    displayName = "Organ synchronisation",
    allowedDependencies = {"audit", "bodies", "directory::sync", "core::error"}
)
package org.mlodzirazem.panel.services.panelapi.bodysync;

import org.jspecify.annotations.NullMarked;
import org.springframework.modulith.ApplicationModule;
