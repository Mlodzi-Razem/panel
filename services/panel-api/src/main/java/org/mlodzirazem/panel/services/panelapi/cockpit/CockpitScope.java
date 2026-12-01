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
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;

import java.util.Map;
import java.util.Set;

/**
 * What a reader of fees may see: everything (global) or the fees of members of the listed districts only. The ledger
 * (bank, cash, documents) belongs to global readers.
 */
public record CockpitScope(boolean global, Set<Long> districtIds) {
    public CockpitScope {
        districtIds = Set.copyOf(districtIds);
    }

    /** No limit at all: global FEES_READ. */
    public static CockpitScope all() {
        return new CockpitScope(true, Set.of());
    }

    /**
     * Whether a tile with these (validated, canonical) parameters may be drawn: ledger tiles need global FEES_READ, a
     * fee tile of a district reader must name one of their districts or name none (all of them).
     */
    public boolean covers(WidgetSpec spec, Map<String, String> params) {
        if (global) {
            return true;
        }

        if (WidgetCatalog.needsGlobal(spec, params) || districtIds.isEmpty()) {
            return false;
        }

        String district = params.get("districtId");

        return district == null || districtIds.contains(Long.parseLong(district));
    }

    public void requireGlobal() {
        if (!global) {
            throw new ForbiddenException("Global FEES_READ is required for the ledger");
        }
    }

    /**
     * The districts the fee figures are limited to; null means no limit.
     *
     * @param requested the district the caller asked for, or null
     */
    public @Nullable Set<Long> districtFilter(@Nullable Long requested) {
        if (global) {
            return requested == null ? null : Set.of(requested);
        }

        if (districtIds.isEmpty() || (requested != null && !districtIds.contains(requested))) {
            throw new ForbiddenException("FEES_READ does not cover this district");
        }

        return requested == null ? districtIds : Set.of(requested);
    }
}
