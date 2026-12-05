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

import com.nimbusds.jwt.JWTClaimsSet;
import lombok.extern.slf4j.Slf4j;
import org.mlodzirazem.panel.services.panelapi.directory.api.GoogleServiceToken;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Slf4j
public class GoogleServiceTokens implements GoogleServiceToken {
    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT = new ParameterizedTypeReference<>() {
    };
    private static final String GRANT_TYPE = "urn:ietf:params:oauth:grant-type:jwt-bearer";
    private static final Duration ASSERTION_LIFETIME = Duration.ofHours(1);
    private static final Duration EXPIRY_MARGIN = Duration.ofMinutes(2);

    private record Cached(String token, Instant expiresAt) {
    }

    private final GoogleDirectoryProperties properties;
    private final GoogleJwtSigner signer;
    private final RestClient restClient;
    private final Clock clock;
    private final Map<String, Cached> cache = new HashMap<>();

    public GoogleServiceTokens(GoogleDirectoryProperties properties, GoogleJwtSigner signer, RestClient restClient,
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
    public synchronized String bearer(String scope) {
        if (!configured()) {
            throw new IllegalStateException(GoogleDirectoryException.Code.NOT_CONFIGURED.name());
        }

        Instant now = clock.instant();
        Cached cached = cache.get(scope);

        if (cached != null && now.isBefore(cached.expiresAt())) {
            return cached.token();
        }

        try {
            String assertion = signer.sign(new JWTClaimsSet.Builder()
                .issuer(properties.serviceAccountEmail())
                .audience(properties.tokenUrl())
                .claim("scope", scope)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(ASSERTION_LIFETIME)))
                .jwtID(UUID.randomUUID().toString())
                .build());

            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", GRANT_TYPE);
            form.add("assertion", assertion);

            Map<String, Object> response = restClient.post()
                .uri(properties.tokenUrl())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON)
                .body(form)
                .retrieve()
                .body(JSON_OBJECT);

            if (response == null || !(response.get("access_token") instanceof String token) || token.isBlank()) {
                throw new IllegalStateException(GoogleDirectoryException.Code.TOKEN_FAILED.name());
            }

            long expiresIn = response.get("expires_in") instanceof Number n ? n.longValue() : 300L;
            cache.put(scope, new Cached(token, now.plusSeconds(expiresIn).minus(EXPIRY_MARGIN)));

            return token;
        } catch (RestClientException e) {
            String status = e instanceof RestClientResponseException rejection
                ? String.valueOf(rejection.getStatusCode())
                : "no response";
            log.warn("Cannot obtain a Google service token: {} {}", e.getClass().getSimpleName(), status);
            throw new IllegalStateException(GoogleDirectoryException.Code.TOKEN_FAILED.name());
        } catch (GoogleDirectoryException e) {
            throw new IllegalStateException(e.code().name());
        }
    }
}
