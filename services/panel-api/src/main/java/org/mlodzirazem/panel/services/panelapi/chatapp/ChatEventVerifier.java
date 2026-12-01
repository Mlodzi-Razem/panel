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

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.MappedJwtClaimSetConverter;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Accepts a request to the Chat events endpoint only when it carries a bearer token that Google signed for this app:
 * RS256 signature against the published keys of {@code chat@system.gserviceaccount.com}, that issuer, {@code aud} equal to
 * the configured audience (project number or URL) and a valid time window. Everything else is refused; the reason is
 * logged as a code only, never the token or its claims.
 */
@Slf4j
public class ChatEventVerifier {
    private final JwtDecoder decoder;

    /** Production: Google's published signing keys of the Chat service account. */
    public ChatEventVerifier(ChatEventsProperties properties) {
        this(NimbusJwtDecoder.withJwkSetUri(properties.jwksUri()).jwsAlgorithm(SignatureAlgorithm.RS256).build(), properties);
    }

    /** For tests and alternative key sources: the decoder must already verify the signature. */
    public ChatEventVerifier(NimbusJwtDecoder decoder, ChatEventsProperties properties) {
        // the issuer is an e-mail address, not a URL: keep it a plain string
        decoder.setClaimSetConverter(MappedJwtClaimSetConverter.withDefaults(
            Map.of(JwtClaimNames.ISS, value -> value == null ? null : value.toString())));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(List.of(
            new JwtTimestampValidator(Duration.ofSeconds(30)),
            claim(JwtClaimNames.ISS, jwt -> properties.issuer().equals(jwt.getClaimAsString(JwtClaimNames.ISS))),
            claim(JwtClaimNames.AUD, jwt -> jwt.getAudience() != null && jwt.getAudience().contains(properties.audience())),
            claim(JwtClaimNames.EXP, jwt -> jwt.getExpiresAt() != null)
        )));
        this.decoder = decoder;
    }

    private static OAuth2TokenValidator<Jwt> claim(String name, java.util.function.Predicate<Jwt> valid) {
        return jwt -> valid.test(jwt)
            ? OAuth2TokenValidatorResult.success()
            : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Invalid claim: " + name, null));
    }

    /** @param authorization the value of the {@code Authorization} header */
    public boolean verify(@Nullable String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return false;
        }

        String token = authorization.substring(7).strip();

        if (token.isEmpty()) {
            return false;
        }

        try {
            decoder.decode(token);

            return true;
        } catch (JwtException e) {
            log.warn("Chat event token rejected: {}", e.getClass().getSimpleName());
        } catch (RuntimeException e) {
            log.warn("Chat event token could not be checked: {}", e.getClass().getSimpleName());
        }

        return false;
    }
}
