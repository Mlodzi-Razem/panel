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

import java.util.List;

/**
 * A widget type of the catalog: its parameters, the size a new tile of it starts with (12-column grid) and whether it
 * shows ledger figures ({@code globalOnly}, so it needs global FEES_READ). A stat tile is ledger-only by its metric,
 * see {@link WidgetCatalog#needsGlobal}.
 */
public record WidgetSpec(String type, List<ParamSpec> params, int defaultWidth, int defaultHeight,
                         boolean globalOnly) {
    public WidgetSpec {
        params = List.copyOf(params);
    }

    public ParamSpec param(String name) {
        return params.stream().filter(p -> p.name().equals(name)).findFirst().orElse(null);
    }
}
