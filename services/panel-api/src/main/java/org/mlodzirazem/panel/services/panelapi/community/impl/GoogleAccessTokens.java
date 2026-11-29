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

package org.mlodzirazem.panel.services.panelapi.community.impl;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.community.CommunityBackendException;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * OAuth access tokens for Google APIs from a service account key (JWT bearer grant, RFC 7523): signs a short JWT
 * with the key, exchanges it at the token endpoint and caches the token per scope set. With a delegated user the
 * token acts as that Workspace user (domain-wide delegation). The key file is read once at startup; its contents
 * are never logged.
 */
final class GoogleAccessTokens {
    private static final String DEFAULT_TOKEN_URI = "https://oauth2.googleapis.com/token";
    private static final long SKEW_SECONDS = 60;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private record Cached(String token, Instant expiresAt) {
    }

    private final String clientEmail;
    private final PrivateKey key;
    private final String tokenUri;
    private final @Nullable String subject;
    private final RestClient rest;
    private final Clock clock;
    private final Map<String, Cached> cache = new HashMap<>();

    GoogleAccessTokens(String clientEmail, PrivateKey key, String tokenUri, @Nullable String subject, RestClient rest,
                       Clock clock) {
        this.clientEmail = clientEmail;
        this.key = key;
        this.tokenUri = tokenUri;
        this.subject = subject == null || subject.isBlank() ? null : subject.strip();
        this.rest = rest;
        this.clock = clock;
    }

    static GoogleAccessTokens fromKeyFile(Path file, @Nullable String subject, RestClient rest, Clock clock) {
        try {
            JsonNode json = JSON.readTree(Files.readString(file, StandardCharsets.UTF_8));
            String pem = json.path("private_key").asString("");
            String email = json.path("client_email").asString("");

            if (pem.isBlank() || email.isBlank()) {
                throw new IllegalStateException("The service account key file has no client_email or private_key");
            }

            String tokenUri = json.path("token_uri").asString(DEFAULT_TOKEN_URI);

            return new GoogleAccessTokens(email, parseKey(pem), tokenUri, subject, rest, clock);
        } catch (java.io.IOException | RuntimeException e) {
            if (e instanceof IllegalStateException ise) {
                throw ise;
            }
            throw new IllegalStateException("The service account key file cannot be read", e);
        }
    }

    static PrivateKey parseKey(String pem) {
        try {
            String base64 = pem.replace("-----BEGIN PRIVATE KEY-----", "").replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");

            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("The service account private key is not a PKCS#8 RSA key", e);
        }
    }

    synchronized String bearer(String scopes) {
        Cached cached = cache.get(scopes);
        Instant now = clock.instant();

        if (cached != null && cached.expiresAt().isAfter(now.plusSeconds(SKEW_SECONDS))) {
            return cached.token();
        }

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer");
        form.add("assertion", assertion(scopes));

        try {
            Map<?, ?> response = rest.post().uri(tokenUri).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(Map.class);

            if (response == null || !(response.get("access_token") instanceof String token)) {
                throw new CommunityBackendException("TOKEN_FAILED");
            }

            long expiresIn = response.get("expires_in") instanceof Number n ? n.longValue() : 300;
            cache.put(scopes, new Cached(token, now.plusSeconds(expiresIn)));

            return token;
        } catch (RestClientException e) {
            throw new CommunityBackendException("TOKEN_FAILED", e);
        }
    }

    String assertion(String scopes) {
        long iat = clock.instant().getEpochSecond();
        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("iss", clientEmail);
        claims.put("scope", scopes);
        claims.put("aud", tokenUri);
        claims.put("iat", iat);
        claims.put("exp", iat + 3600);

        if (subject != null) {
            claims.put("sub", subject);
        }

        String signingInput = base64Url(JSON.writeValueAsString(Map.of("alg", "RS256", "typ", "JWT")))
            + "." + base64Url(JSON.writeValueAsString(claims));

        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(key);
            signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));

            return signingInput + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(signature.sign());
        } catch (GeneralSecurityException e) {
            throw new CommunityBackendException("TOKEN_FAILED", e);
        }
    }

    boolean delegated() {
        return subject != null;
    }

    private static String base64Url(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}
