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

import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jwt.JWT;
import com.nimbusds.jwt.JWTParser;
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

import java.text.ParseException;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Slf4j
public class ChatEventVerifier {
    private final JwtDecoder decoder;

    public ChatEventVerifier(ChatEventsProperties properties) {
        this(NimbusJwtDecoder.withJwkSetUri(properties.jwksUri()).jwsAlgorithm(SignatureAlgorithm.RS256).build(), properties);
    }

    public ChatEventVerifier(NimbusJwtDecoder decoder, ChatEventsProperties properties) {
        decoder.setClaimSetConverter(MappedJwtClaimSetConverter.withDefaults(
            Map.of(JwtClaimNames.ISS, value -> value == null ? null : value.toString())));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(properties.mode() == ChatEventsMode.ADDON
            ? addonValidators(properties) : classicValidators(properties)));
        this.decoder = decoder;
    }

    private static List<OAuth2TokenValidator<Jwt>> classicValidators(ChatEventsProperties properties) {
        return List.of(
            new JwtTimestampValidator(Duration.ofSeconds(30)),
            claim(JwtClaimNames.ISS, jwt -> properties.issuer().equals(jwt.getClaimAsString(JwtClaimNames.ISS))),
            claim(JwtClaimNames.AUD, jwt -> jwt.getAudience() != null && jwt.getAudience().contains(properties.audience())),
            claim(JwtClaimNames.EXP, jwt -> jwt.getExpiresAt() != null)
        );
    }

    private static List<OAuth2TokenValidator<Jwt>> addonValidators(ChatEventsProperties properties) {
        return List.of(
            new JwtTimestampValidator(Duration.ofSeconds(30)),
            claim(JwtClaimNames.ISS, jwt -> {
                String iss = jwt.getClaimAsString(JwtClaimNames.ISS);

                return properties.issuer().equals(iss) || "accounts.google.com".equals(iss);
            }),
            claim(JwtClaimNames.AUD, jwt -> jwt.getAudience() != null && jwt.getAudience().contains(properties.endpointUrl())),
            claim("email", jwt -> properties.addonServiceAccount().equals(jwt.getClaimAsString("email"))),
            claim("email_verified", jwt -> Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified"))),
            claim(JwtClaimNames.EXP, jwt -> jwt.getExpiresAt() != null)
        );
    }

    private static OAuth2TokenValidator<Jwt> claim(String name, java.util.function.Predicate<Jwt> valid) {
        return jwt -> valid.test(jwt)
            ? OAuth2TokenValidatorResult.success()
            : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Invalid claim: " + name, null));
    }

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
            log.warn("Chat event token rejected: {} ({}); {}", e.getClass().getSimpleName(), e.getMessage(), unverifiedHeader(token));
        } catch (RuntimeException e) {
            log.warn("Chat event token could not be checked: {}", e.getClass().getSimpleName());
        }

        return false;
    }

    private static String unverifiedHeader(String token) {
        try {
            JWT jwt = JWTParser.parse(token);
            String kid = jwt.getHeader() instanceof JWSHeader jws ? jws.getKeyID() : null;

            return "iss=" + jwt.getJWTClaimsSet().getIssuer() + " aud=" + jwt.getJWTClaimsSet().getAudience() + " kid=" + kid;
        } catch (ParseException | RuntimeException e) {
            return "unparsable";
        }
    }
}
