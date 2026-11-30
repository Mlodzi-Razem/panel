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
import org.jspecify.annotations.Nullable;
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
import java.util.Map;
import java.util.UUID;

/**
 * The delegated access token of the Panel service account (OAuth 2.0 JWT bearer grant, RFC 7523): a one-hour RS256
 * assertion with {@code iss} = service account, {@code sub} = delegated admin, {@code scope}, {@code aud} = token
 * endpoint, exchanged for an access token that is cached until two minutes before it expires. The assertion is signed by
 * a {@link GoogleJwtSigner} (service account key or workload identity). Failures carry a
 * {@link GoogleDirectoryException.Code} only.
 */
@Slf4j
public class GoogleAccessToken {
    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT = new ParameterizedTypeReference<>() {
    };
    private static final String GRANT_TYPE = "urn:ietf:params:oauth:grant-type:jwt-bearer";
    private static final Duration ASSERTION_LIFETIME = Duration.ofHours(1);
    private static final Duration EXPIRY_MARGIN = Duration.ofMinutes(2);

    private final GoogleDirectoryProperties properties;
    private final GoogleJwtSigner signer;
    private final RestClient restClient;
    private final Clock clock;

    private @Nullable String accessToken;
    private Instant accessTokenExpiresAt = Instant.EPOCH;

    public GoogleAccessToken(GoogleDirectoryProperties properties, RestClient restClient, Clock clock) {
        this(properties, new PrivateKeyJwtSigner(properties.privateKey()), restClient, clock);
    }

    public GoogleAccessToken(GoogleDirectoryProperties properties, GoogleJwtSigner signer, RestClient restClient,
                             Clock clock) {
        this.properties = properties;
        this.signer = signer;
        this.restClient = restClient;
        this.clock = clock;
    }

    public synchronized String bearer() {
        if (!properties.enabled()) {
            throw new GoogleDirectoryException(GoogleDirectoryException.Code.DISABLED);
        }

        if (properties.serviceAccountEmail().isBlank() || properties.delegatedAdmin().isBlank() || !signer.configured()) {
            throw new GoogleDirectoryException(GoogleDirectoryException.Code.NOT_CONFIGURED);
        }

        Instant now = clock.instant();

        if (accessToken != null && now.isBefore(accessTokenExpiresAt)) {
            return accessToken;
        }

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", GRANT_TYPE);
        form.add("assertion", assertion(now));

        Map<String, Object> response;
        try {
            response = restClient.post()
                .uri(properties.tokenUrl())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON)
                .body(form)
                .retrieve()
                .body(JSON_OBJECT);
        } catch (RestClientException e) {
            // No cause and no body: the token endpoint error text quotes the request.
            String status = e instanceof RestClientResponseException rejection
                ? String.valueOf(rejection.getStatusCode())
                : "no response";
            log.warn("Cannot obtain a Google Directory token: {} {}", e.getClass().getSimpleName(), status);
            throw new GoogleDirectoryException(GoogleDirectoryException.Code.TOKEN_FAILED);
        }

        if (response == null || !(response.get("access_token") instanceof String token) || token.isBlank()) {
            throw new GoogleDirectoryException(GoogleDirectoryException.Code.TOKEN_FAILED);
        }

        long expiresIn = response.get("expires_in") instanceof Number n ? n.longValue() : 300L;
        accessToken = token;
        accessTokenExpiresAt = now.plusSeconds(expiresIn).minus(EXPIRY_MARGIN);
        return token;
    }

    private String assertion(Instant now) {
        return signer.sign(new JWTClaimsSet.Builder()
            .issuer(properties.serviceAccountEmail())
            .subject(properties.delegatedAdmin())
            .audience(properties.tokenUrl())
            .claim("scope", String.join(" ", properties.scopes()))
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plus(ASSERTION_LIFETIME)))
            .jwtID(UUID.randomUUID().toString())
            .build());
    }
}
