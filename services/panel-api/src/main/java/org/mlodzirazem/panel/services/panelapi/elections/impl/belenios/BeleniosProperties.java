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
package org.mlodzirazem.panel.services.panelapi.elections.impl.belenios;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("panel.elections.belenios")
public record BeleniosProperties(
    @DefaultValue("false") boolean enabled,
    @DefaultValue("") String baseUrl,
    @DefaultValue("panel") String adminService,
    @DefaultValue("") String adminUsername,
    @DefaultValue("") String adminPassword
) {
    public BeleniosProperties {
        baseUrl = baseUrl == null ? "" : baseUrl.strip();
        adminService = adminService == null || adminService.isBlank() ? "panel" : adminService.strip();
        adminUsername = adminUsername == null ? "" : adminUsername.strip();
        adminPassword = adminPassword == null ? "" : adminPassword;

        if (enabled && baseUrl.isEmpty()) {
            throw new IllegalStateException("panel.elections.belenios.base-url is required when Belenios is enabled");
        }

        if (enabled && adminUsername.isEmpty()) {
            throw new IllegalStateException("panel.elections.belenios.admin-username is required when Belenios is enabled");
        }

        if (enabled && adminPassword.isEmpty()) {
            throw new IllegalStateException("panel.elections.belenios.admin-password is required when Belenios is enabled");
        }
    }

    @Override
    public String toString() {
        return "BeleniosProperties[enabled=" + enabled + ", baseUrl=" + baseUrl + ", adminService=" + adminService
            + ", adminUsername=" + adminUsername + ", adminPassword=***]";
    }
}
