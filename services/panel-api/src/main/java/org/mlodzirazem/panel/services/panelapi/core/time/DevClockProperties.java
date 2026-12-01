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

package org.mlodzirazem.panel.services.panelapi.core.time;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "panel.dev")
public record DevClockProperties(@Nullable Integer clockOffsetDays) {
    public static final int MAX_OFFSET_DAYS = 3660;

    public static final String DEVIATION_PROFILE = "dev";

    public static final java.util.Set<String> PRODUCTION_PROFILES = java.util.Set.of("prod", "production");

    public DevClockProperties {
        clockOffsetDays = clockOffsetDays == null ? 0 : clockOffsetDays;

        if (clockOffsetDays < 0 || clockOffsetDays > MAX_OFFSET_DAYS) {
            throw new IllegalStateException(
                "panel.dev.clock-offset-days must be between 0 and " + MAX_OFFSET_DAYS
                    + " days (PANEL_DEV_CLOCK_OFFSET_DAYS)");
        }
    }
}
