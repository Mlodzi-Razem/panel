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

package org.mlodzirazem.panel.services.panelapi.directory.google;

import org.mlodzirazem.panel.services.panelapi.directory.api.GoogleDelegatedToken;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * {@link GoogleDelegatedToken} on top of {@link GoogleAccessToken}: one cached token per (subject, scope), built from
 * the Directory properties' service account with the subject and scope swapped in. No second JWT implementation.
 */
public class GoogleDelegatedTokens implements GoogleDelegatedToken {
    private final GoogleDirectoryProperties properties;
    private final GoogleJwtSigner signer;
    private final RestClient restClient;
    private final Clock clock;
    private final Map<String, GoogleAccessToken> tokens = new HashMap<>();

    public GoogleDelegatedTokens(GoogleDirectoryProperties properties, RestClient restClient, Clock clock) {
        this(properties, new PrivateKeyJwtSigner(properties.privateKey()), restClient, clock);
    }

    public GoogleDelegatedTokens(GoogleDirectoryProperties properties, GoogleJwtSigner signer, RestClient restClient,
                                 Clock clock) {
        this.properties = properties;
        this.signer = signer;
        this.restClient = restClient;
        this.clock = clock;
    }

    @Override
    public boolean configured() {
        return !properties.serviceAccountEmail().isBlank() && signer.configured();
    }

    @Override
    public String bearer(String subject, String scope) {
        if (!configured()) {
            throw new IllegalStateException(GoogleDirectoryException.Code.NOT_CONFIGURED.name());
        }

        try {
            return token(subject, scope).bearer();
        } catch (GoogleDirectoryException e) {
            throw new IllegalStateException(e.code().name());
        }
    }

    private synchronized GoogleAccessToken token(String subject, String scope) {
        return tokens.computeIfAbsent(subject + '\n' + scope, key -> new GoogleAccessToken(
            new GoogleDirectoryProperties(true, false, properties.workspaceDomain(), properties.customer(),
                properties.serviceAccountEmail(), properties.privateKey(), subject, properties.apiUrl(),
                properties.tokenUrl(), List.of(scope)),
            signer, restClient, clock));
    }
}
