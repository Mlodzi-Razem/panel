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

package org.mlodzirazem.panel.services.panelapi.api.v1.start;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;

/**
 * {@code panel.start.links.<key>}: addresses of the quick links of the start page. Keys: {@code mail}, {@code chat},
 * {@code calendar}, {@code drive}, {@code wiki}, {@code help}; an empty or missing address hides the link
 * ({@code kawiarnia} and {@code panel} are pages of the Panel itself and need no address). Plain properties, set per
 * environment ({@code PANEL_START_LINK_MAIL} ...): the addresses change rarely and need no editor or migration.
 */
@ConfigurationProperties("panel.start")
public record StartProperties(Map<String, String> links) {
    public StartProperties {
        links = links == null ? Map.of() : Map.copyOf(links);
    }
}
