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

package org.mlodzirazem.panel.services.panelapi.api.security;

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
import java.util.Locale;
import java.util.Optional;

/**
 * Verifies a Google ID token that panel-web forwards in the service token ({@code idt} claim): RS256 signature
 * against Google's JWKS (cached by the decoder), {@code iss}, {@code aud} = the Panel OAuth client, {@code exp}, the
 * hosted domain {@code hd} and the e-mail domain = the Workspace domain, {@code email_verified}, and {@code sub} equal
 * to the subject the service token carries. Failures yield empty and log the reason code only, never the token or its
 * claims.
 */
@Slf4j
public class GoogleIdTokenVerifier {
    /** What a verified token vouches for. */
    public record Verified(String subject, String email, String hostedDomain) {
        @Override
        public String toString() {
            return "Verified[redacted]";
        }
    }

    private final JwtDecoder decoder;
    private final String workspaceDomain;

    /** Production: Google's published signing keys. */
    public GoogleIdTokenVerifier(IdentityProperties.Google properties) {
        this(NimbusJwtDecoder.withJwkSetUri(properties.jwksUri())
                             .jwsAlgorithm(SignatureAlgorithm.RS256)
                             .build(),
            properties);
    }

    /** For tests and alternative key sources: the decoder must already verify the signature. */
    public GoogleIdTokenVerifier(NimbusJwtDecoder decoder, IdentityProperties.Google properties) {
        this.decoder = configure(decoder, properties);
        this.workspaceDomain = properties.workspaceDomain();
    }

    private static NimbusJwtDecoder configure(NimbusJwtDecoder decoder, IdentityProperties.Google properties) {
        // Google also issues the bare "accounts.google.com", which is not a URL: keep iss a plain string
        decoder.setClaimSetConverter(MappedJwtClaimSetConverter.withDefaults(
            Map.of(JwtClaimNames.ISS, value -> value == null ? null : value.toString())));
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(List.of(
            new JwtTimestampValidator(Duration.ofSeconds(30)),
            claim(JwtClaimNames.ISS, jwt -> properties.issuers().contains(jwt.getClaimAsString(JwtClaimNames.ISS))),
            claim(JwtClaimNames.AUD, jwt -> jwt.getAudience() != null && jwt.getAudience().contains(properties.clientId())),
            claim(JwtClaimNames.EXP, jwt -> jwt.getExpiresAt() != null),
            claim(JwtClaimNames.SUB, jwt -> notBlank(jwt.getSubject()))
        )));
        return decoder;
    }

    private static OAuth2TokenValidator<Jwt> claim(String name, java.util.function.Predicate<Jwt> valid) {
        return jwt -> valid.test(jwt)
            ? OAuth2TokenValidatorResult.success()
            : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Invalid claim: " + name, null));
    }

    /**
     * @param idToken         the compact ID token
     * @param expectedSubject the {@code sub} of the service token; the ID token must be of the same account
     */
    public Optional<Verified> verify(@Nullable String idToken, String expectedSubject) {
        if (idToken == null || idToken.isBlank()) {
            return Optional.empty();
        }

        Jwt jwt;
        try {
            jwt = decoder.decode(idToken);
        } catch (JwtException e) {
            log.warn("Google ID token rejected: {}", e.getClass().getSimpleName());
            return Optional.empty();
        } catch (RuntimeException e) {
            log.warn("Google ID token could not be checked: {}", e.getClass().getSimpleName());
            return Optional.empty();
        }

        String subject = jwt.getSubject();
        String email = jwt.getClaimAsString("email");
        String hostedDomain = jwt.getClaimAsString("hd");

        if (!expectedSubject.equals(subject)) {
            return reject("SUBJECT_MISMATCH");
        }

        if (!Boolean.TRUE.equals(jwt.getClaim("email_verified"))) {
            return reject("EMAIL_NOT_VERIFIED");
        }

        if (hostedDomain == null || !hostedDomain.strip().toLowerCase(Locale.ROOT).equals(workspaceDomain)) {
            return reject("HOSTED_DOMAIN");
        }

        if (!notBlank(email) || !domainOf(email).equals(workspaceDomain)) {
            return reject("EMAIL_DOMAIN");
        }

        return Optional.of(new Verified(subject, email.strip().toLowerCase(Locale.ROOT), workspaceDomain));
    }

    private static Optional<Verified> reject(String code) {
        log.warn("Google ID token rejected: {}", code);
        return Optional.empty();
    }

    private static boolean notBlank(@Nullable String value) {
        return value != null && !value.isBlank();
    }

    private static String domainOf(String email) {
        int at = email.lastIndexOf('@');
        return at < 0 ? "" : email.substring(at + 1).strip().toLowerCase(Locale.ROOT);
    }
}
