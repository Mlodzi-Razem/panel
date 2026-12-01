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

package org.mlodzirazem.panel.services.panelapi.chatapp;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Locale;

@ConfigurationProperties("panel.chat.events")
public record ChatEventsProperties(
    boolean enabled,
    String audience,
    String issuer,
    String jwksUri,
    String workspaceDomain,
    Integer commandPanel,
    Integer commandCases,
    Integer commandFees,
    ChatEventsMode mode,
    String endpointUrl,
    String addonServiceAccount
) {
    public static final String DEFAULT_ISSUER = "chat@system.gserviceaccount.com";
    public static final String DEFAULT_JWKS = "https://www.googleapis.com/service_accounts/v1/jwk/chat@system.gserviceaccount.com";

    public static final String ADDON_ISSUER = "https://accounts.google.com";
    public static final String ADDON_JWKS = "https://www.googleapis.com/oauth2/v3/certs";

    public ChatEventsProperties {
        mode = mode == null ? ChatEventsMode.CLASSIC : mode;
        boolean addon = mode == ChatEventsMode.ADDON;
        audience = audience == null ? "" : audience.strip();
        issuer = issuer == null || issuer.isBlank() ? (addon ? ADDON_ISSUER : DEFAULT_ISSUER) : issuer.strip();
        jwksUri = jwksUri == null || jwksUri.isBlank() ? (addon ? ADDON_JWKS : DEFAULT_JWKS) : jwksUri.strip();
        endpointUrl = endpointUrl == null ? "" : endpointUrl.strip();
        addonServiceAccount = addonServiceAccount != null && !addonServiceAccount.isBlank()
            ? addonServiceAccount.strip()
            : audience.isEmpty() ? "" : "service-" + audience + "@gcp-sa-gsuiteaddons.iam.gserviceaccount.com";
        workspaceDomain = workspaceDomain == null || workspaceDomain.isBlank()
            ? "mlodzirazem.org" : workspaceDomain.strip().toLowerCase(Locale.ROOT);
        commandPanel = commandPanel == null ? 1 : commandPanel;
        commandCases = commandCases == null ? 2 : commandCases;
        commandFees = commandFees == null ? 3 : commandFees;

        if (enabled && !addon && audience.isEmpty()) {
            throw new IllegalStateException("panel.chat.events.audience is required when the Chat events endpoint is enabled");
        }

        if (enabled && addon && endpointUrl.isEmpty()) {
            throw new IllegalStateException("panel.chat.events.endpoint-url is required in ADDON mode");
        }

        if (enabled && addon && addonServiceAccount.isEmpty()) {
            throw new IllegalStateException("panel.chat.events.addon-service-account or audience is required in ADDON mode");
        }
    }
}
