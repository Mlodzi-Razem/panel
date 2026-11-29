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

/**
 * {@code panel.identity.*}: which identity provider panel-web signs members in with (env
 * {@code PANEL_IDENTITY_PROVIDER}, the same name panel-web reads). {@code entra} (the default) is the Microsoft 365
 * behaviour and needs nothing of Google; {@code google} switches the first-sign-in link to the Google Workspace rules
 * and makes panel-api verify the Google ID token that panel-web forwards.
 *
 * @param provider the provider, {@code entra} or {@code google}
 * @param google   Google settings, read only when the provider is {@code google}
 */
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

    /**
     * @param clientId                 the OAuth client ID of the Panel web client: the {@code aud} of Google ID tokens
     * @param workspaceDomain          the Workspace primary domain: the required {@code hd} claim and e-mail domain
     * @param jwksUri                  Google's signing keys
     * @param issuers                  accepted {@code iss} values
     * @param allowUnverifiedEmailLink development only: link by the e-mail the web app reports, without an ID token
     *                                 (dev-login); refused unless the {@code dev} profile is active
     */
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
