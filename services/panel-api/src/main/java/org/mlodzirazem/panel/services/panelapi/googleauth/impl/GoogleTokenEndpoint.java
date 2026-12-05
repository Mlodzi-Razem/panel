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

package org.mlodzirazem.panel.services.panelapi.googleauth.impl;

import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

class GoogleTokenEndpoint {
    record Refreshed(String accessToken, long expiresInSeconds, List<String> scopes, @Nullable String refreshToken) {
        @Override
        public String toString() {
            return "Refreshed[redacted]";
        }
    }

    static class InvalidGrantException extends RuntimeException {
        InvalidGrantException() {
            super("invalid_grant", null, false, false);
        }
    }

    static class UnavailableException extends RuntimeException {
        UnavailableException(String code) {
            super(code, null, false, false);
        }
    }

    private final RestClient restClient;
    private final GoogleOAuthProperties properties;
    private final String clientId;

    GoogleTokenEndpoint(GoogleOAuthProperties properties, String clientId) {
        this(RestClient.builder().requestFactory(timeouts()).build(), properties, clientId);
    }

    GoogleTokenEndpoint(RestClient restClient, GoogleOAuthProperties properties, String clientId) {
        this.restClient = restClient;
        this.properties = properties;
        this.clientId = clientId;
    }

    Refreshed refresh(String refreshToken) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);
        form.add("client_id", clientId);
        form.add("client_secret", properties.clientSecret());

        try {
            Map<?, ?> body = restClient.post()
                .uri(properties.tokenUrl())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(Map.class);

            if (body == null || !(body.get("access_token") instanceof String access) || access.isBlank()) {
                throw new UnavailableException("EMPTY_RESPONSE");
            }

            long expires = body.get("expires_in") instanceof Number n ? n.longValue() : 3600;
            List<String> scopes = body.get("scope") instanceof String s && !s.isBlank()
                ? Arrays.asList(s.strip().split("\\s+")) : List.of();
            String rotated = body.get("refresh_token") instanceof String r && !r.isBlank() ? r : null;

            return new Refreshed(access, expires, scopes, rotated);
        } catch (RestClientResponseException e) {
            if (invalidGrant(e)) {
                throw new InvalidGrantException();
            }

            throw new UnavailableException("HTTP_" + e.getStatusCode().value());
        } catch (RestClientException e) {
            throw new UnavailableException("UNREACHABLE");
        }
    }

    boolean revoke(String token) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("token", token);

        try {
            restClient.post()
                .uri(properties.revokeUrl())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .toBodilessEntity();

            return true;
        } catch (RestClientException e) {
            return false;
        }
    }

    private static boolean invalidGrant(RestClientResponseException e) {
        if (e.getStatusCode().value() != 400 && e.getStatusCode().value() != 401) {
            return false;
        }

        try {
            Map<?, ?> parsed = e.getResponseBodyAs(Map.class);

            return parsed != null && "invalid_grant".equals(parsed.get("error"));
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(15));
        return factory;
    }
}
