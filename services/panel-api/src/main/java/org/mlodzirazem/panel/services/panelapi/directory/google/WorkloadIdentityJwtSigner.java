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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * Signs assertions without a service account key: projected pod token → STS token exchange (RFC 8693) → federated
 * access token → IAM Credentials {@code signJwt} on the service account. The federated token is cached until two
 * minutes before it expires. Nothing of the tokens or of Google's error bodies is logged; failures carry
 * {@link GoogleDirectoryException.Code#FEDERATION_FAILED} only.
 */
@Slf4j
public class WorkloadIdentityJwtSigner implements GoogleJwtSigner {
    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT = new ParameterizedTypeReference<>() {
    };
    private static final Duration EXPIRY_MARGIN = Duration.ofMinutes(2);
    private static final String CLOUD_PLATFORM = "https://www.googleapis.com/auth/cloud-platform";

    private final GoogleWorkloadIdentityProperties properties;
    private final String serviceAccountEmail;
    private final RestClient restClient;
    private final Clock clock;

    private @Nullable String federatedToken;
    private Instant federatedTokenExpiresAt = Instant.EPOCH;

    public WorkloadIdentityJwtSigner(GoogleWorkloadIdentityProperties properties, String serviceAccountEmail,
                                     RestClient restClient, Clock clock) {
        this.properties = properties;
        this.serviceAccountEmail = serviceAccountEmail.strip();
        this.restClient = restClient;
        this.clock = clock;
    }

    @Override
    public boolean configured() {
        return properties.configured() && !serviceAccountEmail.isBlank();
    }

    @Override
    public String sign(JWTClaimsSet claims) {
        Map<String, Object> response = call("signJwt", () -> restClient.post()
            .uri(properties.iamCredentialsUrl() + "/v1/projects/-/serviceAccounts/{account}:signJwt", serviceAccountEmail)
            .headers(h -> h.setBearerAuth(federatedToken()))
            .contentType(MediaType.APPLICATION_JSON)
            .accept(MediaType.APPLICATION_JSON)
            .body(Map.of("payload", claims.toString()))
            .retrieve()
            .body(JSON_OBJECT));

        if (!(response.get("signedJwt") instanceof String jwt) || jwt.isBlank()) {
            throw new GoogleDirectoryException(GoogleDirectoryException.Code.FEDERATION_FAILED);
        }

        return jwt;
    }

    private synchronized String federatedToken() {
        Instant now = clock.instant();

        if (federatedToken != null && now.isBefore(federatedTokenExpiresAt)) {
            return federatedToken;
        }

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "urn:ietf:params:oauth:grant-type:token-exchange");
        form.add("audience", properties.audience());
        form.add("scope", CLOUD_PLATFORM);
        form.add("requested_token_type", "urn:ietf:params:oauth:token-type:access_token");
        form.add("subject_token_type", "urn:ietf:params:oauth:token-type:jwt");
        form.add("subject_token", podToken());

        Map<String, Object> response = call("STS", () -> restClient.post()
            .uri(properties.stsUrl())
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .accept(MediaType.APPLICATION_JSON)
            .body(form)
            .retrieve()
            .body(JSON_OBJECT));

        if (!(response.get("access_token") instanceof String token) || token.isBlank()) {
            throw new GoogleDirectoryException(GoogleDirectoryException.Code.FEDERATION_FAILED);
        }

        long expiresIn = response.get("expires_in") instanceof Number n ? n.longValue() : 300L;
        federatedToken = token;
        federatedTokenExpiresAt = now.plusSeconds(expiresIn).minus(EXPIRY_MARGIN);
        return token;
    }

    private String podToken() {
        try {
            String token = Files.readString(Path.of(properties.tokenFile())).strip();

            if (token.isEmpty()) {
                throw new GoogleDirectoryException(GoogleDirectoryException.Code.FEDERATION_FAILED);
            }

            return token;
        } catch (IOException | SecurityException e) {
            log.warn("Cannot read the projected service account token: {}", e.getClass().getSimpleName());
            throw new GoogleDirectoryException(GoogleDirectoryException.Code.FEDERATION_FAILED);
        }
    }

    private static Map<String, Object> call(String step, java.util.function.Supplier<@Nullable Map<String, Object>> request) {
        try {
            Map<String, Object> response = request.get();

            if (response == null) {
                throw new GoogleDirectoryException(GoogleDirectoryException.Code.FEDERATION_FAILED);
            }

            return response;
        } catch (RestClientException e) {
            // No cause and no body: Google's error text may quote the request.
            String status = e instanceof RestClientResponseException rejection
                ? String.valueOf(rejection.getStatusCode())
                : "no response";
            log.warn("Workload identity {} failed: {} {}", step, e.getClass().getSimpleName(), status);
            throw new GoogleDirectoryException(GoogleDirectoryException.Code.FEDERATION_FAILED);
        }
    }
}
