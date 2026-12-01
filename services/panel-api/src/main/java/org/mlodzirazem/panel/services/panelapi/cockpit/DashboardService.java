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

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Dashboards: private ones belong to their owner, shared ones are readable by every reader of fees and editable by
 * global FEES_MANAGE. The default shared dashboard cannot be deleted. Callers check FEES_READ before using this.
 */
public interface DashboardService {
    /**
     * Own and shared dashboards, the default first; layouts are left out. A reader without global FEES_READ does not
     * see shared dashboards they cannot draw in full, and their default is the first shared one they can.
     */
    List<DashboardView> list(CockpitViewer viewer);

    /** A dashboard the viewer may see (a shared one only if they can draw it in full), with its layout. */
    DashboardView get(CockpitViewer viewer, long id);

    /** Creates a dashboard; {@code shared} needs manager rights. The layout is validated against the catalog. */
    DashboardView create(CockpitViewer viewer, String name, boolean shared, List<Tile> layout);

    /** Renames and/or replaces the layout; a null argument keeps the current value. */
    DashboardView update(CockpitViewer viewer, long id, @Nullable String name, @Nullable List<Tile> layout);

    void delete(CockpitViewer viewer, long id);

    /** A copy owned by the viewer (private unless {@code shared} and the viewer is a manager). */
    DashboardView duplicate(CockpitViewer viewer, long id, String name, boolean shared);
}
