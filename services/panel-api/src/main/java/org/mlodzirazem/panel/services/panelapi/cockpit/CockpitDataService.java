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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Aggregations behind the widgets, computed in SQL. Ledger figures (bank, cash, documents) need global FEES_READ;
 * fee figures (collection, arrears) are limited to the districts of the scope.
 */
public interface CockpitDataService {
    /**
     * Data of one widget.
     *
     * @param widget a catalog widget type
     * @param params the parameters of the widget (validated here, defaults applied)
     * @param from   explicit start of the period, overriding the {@code range} parameter, or null
     * @param to     explicit end of the period, or null
     * @return one of the records of {@link CockpitData}
     */
    Object data(String widget, Map<String, String> params, @Nullable LocalDate from, @Nullable LocalDate to,
                CockpitScope scope);

    /** The categories of the ledger (active first), for the category parameter of widgets. */
    List<CockpitData.Category> categories();
}
