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

package org.mlodzirazem.panel.services.panelapi.api.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;
import java.util.Locale;

@ConfigurationProperties("panel.identity")
public record IdentityProperties(
    @DefaultValue("entra") String provider,
    @DefaultValue Google google
) {
    public IdentityProperties {
        provider = provider.isBlank() ? "entra" : provider.strip().toLowerCase(Locale.ROOT);

        if (!provider.equals("entra") && !provider.equals("google")) {
            throw new IllegalStateException("panel.identity.provider (env PANEL_IDENTITY_PROVIDER) must be 'entra' or 'google'");
        }

        if (provider.equals("google") && google.clientId().isBlank()) {
            throw new IllegalStateException(
                "panel.identity.google.client-id (env PANEL_GOOGLE_CLIENT_ID) is required when the identity provider is google");
        }
    }

    public boolean googleMode() {
        return provider.equals("google");
    }

    public record Google(
        @DefaultValue("") String clientId,
        @DefaultValue("mlodzirazem.org") String workspaceDomain,
        @DefaultValue("https://www.googleapis.com/oauth2/v3/certs") String jwksUri,
        @DefaultValue({"https://accounts.google.com", "accounts.google.com"}) List<String> issuers,
        @DefaultValue("false") boolean allowUnverifiedEmailLink
    ) {
        public Google {
            clientId = clientId.strip();
            workspaceDomain = workspaceDomain.strip().toLowerCase(Locale.ROOT);
        }
    }
}
