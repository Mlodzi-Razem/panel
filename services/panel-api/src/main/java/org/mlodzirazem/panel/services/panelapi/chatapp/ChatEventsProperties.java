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

/**
 * {@code panel.chat.events.*}: the endpoint the Google Chat app (Panel MR) calls with its events. Off by default; when it
 * is on, {@code audience} (the Google Cloud project number or the endpoint URL, as configured in the Chat app) is
 * required, so that a token meant for something else is never accepted.
 *
 * <ul>
 *     <li>{@code issuer} - {@code chat@system.gserviceaccount.com}; {@code jwksUri} - Google's keys of that account.</li>
 *     <li>{@code workspaceDomain} - only users of this domain are served.</li>
 *     <li>{@code commandPanel/commandCases/commandFees} - the command ids set in the Chat app configuration
 *     ({@code /panel}, {@code /sprawy}, {@code /skladki}); a message that starts with the command name is served too.</li>
 * </ul>
 */
@ConfigurationProperties("panel.chat.events")
public record ChatEventsProperties(
    boolean enabled,
    String audience,
    String issuer,
    String jwksUri,
    String workspaceDomain,
    Integer commandPanel,
    Integer commandCases,
    Integer commandFees
) {
    public static final String DEFAULT_ISSUER = "chat@system.gserviceaccount.com";
    public static final String DEFAULT_JWKS = "https://www.googleapis.com/service_accounts/v1/jwk/chat@system.gserviceaccount.com";

    public ChatEventsProperties {
        audience = audience == null ? "" : audience.strip();
        issuer = issuer == null || issuer.isBlank() ? DEFAULT_ISSUER : issuer.strip();
        jwksUri = jwksUri == null || jwksUri.isBlank() ? DEFAULT_JWKS : jwksUri.strip();
        workspaceDomain = workspaceDomain == null || workspaceDomain.isBlank()
            ? "mlodzirazem.org" : workspaceDomain.strip().toLowerCase(Locale.ROOT);
        commandPanel = commandPanel == null ? 1 : commandPanel;
        commandCases = commandCases == null ? 2 : commandCases;
        commandFees = commandFees == null ? 3 : commandFees;

        if (enabled && audience.isEmpty()) {
            throw new IllegalStateException("panel.chat.events.audience is required when the Chat events endpoint is enabled");
        }
    }
}
