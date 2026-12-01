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

package org.mlodzirazem.panel.services.panelapi.directory.google;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * The business-card part of a Directory user, held in memory for one operation. {@code title} and {@code department}
 * come from the primary {@code organizations} entry; {@code buildingId} from the {@code desk} location. The raw lists
 * are kept so that a write preserves every key and entry the Panel does not own.
 */
public record GoogleProfile(
    String title,
    String department,
    @Nullable String buildingId,
    @Nullable String thumbnailPhotoUrl,
    List<Map<String, Object>> organizations,
    List<Map<String, Object>> locations
) {
    @Override
    public String toString() {
        return "GoogleProfile[redacted]";
    }
}
