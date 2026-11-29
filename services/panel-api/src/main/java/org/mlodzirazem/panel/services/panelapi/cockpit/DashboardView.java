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

package org.mlodzirazem.panel.services.panelapi.cockpit;

import java.time.Instant;
import java.util.List;

/**
 * @param ownedByViewer the viewer made it (owner of a private one, creator of a shared one is not tracked here)
 * @param editable      the viewer may change or delete it
 * @param layout        empty in listings
 */
public record DashboardView(
    long id,
    String name,
    boolean shared,
    boolean defaultDashboard,
    boolean ownedByViewer,
    boolean editable,
    Instant updatedAt,
    List<Tile> layout
) {
    public DashboardView {
        layout = List.copyOf(layout);
    }
}
