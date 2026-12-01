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

public interface DashboardService {
    List<DashboardView> list(CockpitViewer viewer);

    DashboardView get(CockpitViewer viewer, long id);

    DashboardView create(CockpitViewer viewer, String name, boolean shared, List<Tile> layout);

    DashboardView update(CockpitViewer viewer, long id, @Nullable String name, @Nullable List<Tile> layout);

    void delete(CockpitViewer viewer, long id);

    DashboardView duplicate(CockpitViewer viewer, long id, String name, boolean shared);
}
