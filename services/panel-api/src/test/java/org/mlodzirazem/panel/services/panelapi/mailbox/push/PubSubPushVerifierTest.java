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

package org.mlodzirazem.panel.services.panelapi.mailbox.push;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

class PubSubPushVerifierTest {
    private static final String AUDIENCE = "https://panel.example.org/mailbox/push";
    private static final String SERVICE_ACCOUNT = "push-sa@panel-project.iam.gserviceaccount.com";
    private static final KeyPair GOOGLE = keys();

    private final MailboxPushProperties properties = new MailboxPushProperties(true,
        "projects/panel-project/topics/gmail", AUDIENCE, SERVICE_ACCOUNT, null);
    private final PubSubPushVerifier verifier = new PubSubPushVerifier(
        NimbusJwtDecoder.withPublicKey((RSAPublicKey) GOOGLE.getPublic()).build(), properties);

    private static KeyPair keys() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);

            return generator.generateKeyPair();
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String token(String issuer, String audience, String email, Object emailVerified) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(issuer).audience(audience)
            .claim("email", email).claim("email_verified", emailVerified)
            .issueTime(Date.from(Instant.now().minusSeconds(10)))
            .expirationTime(Date.from(Instant.now().plusSeconds(300))).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).type(JOSEObjectType.JWT).build(), claims);
        jwt.sign(new RSASSASigner((RSAPrivateKey) GOOGLE.getPrivate()));

        return "Bearer " + jwt.serialize();
    }

    @Test
    void acceptsTokenFromGooglePushServiceAccount() throws Exception {
        assertThat(verifier.verify(token("https://accounts.google.com", AUDIENCE, SERVICE_ACCOUNT, true))).isTrue();
    }

    @Test
    void acceptsBareGoogleIssuer() throws Exception {
        assertThat(verifier.verify(token("accounts.google.com", AUDIENCE, SERVICE_ACCOUNT, true))).isTrue();
    }

    @Test
    void rejectsWrongAudience() throws Exception {
        assertThat(verifier.verify(token("https://accounts.google.com", "https://evil.example.org", SERVICE_ACCOUNT, true)))
            .isFalse();
    }

    @Test
    void rejectsWrongServiceAccount() throws Exception {
        assertThat(verifier.verify(token("https://accounts.google.com", AUDIENCE, "other@example.org", true))).isFalse();
    }

    @Test
    void rejectsUnverifiedEmail() throws Exception {
        assertThat(verifier.verify(token("https://accounts.google.com", AUDIENCE, SERVICE_ACCOUNT, false))).isFalse();
    }

    @Test
    void rejectsForeignIssuer() throws Exception {
        assertThat(verifier.verify(token("https://issuer.example.org", AUDIENCE, SERVICE_ACCOUNT, true))).isFalse();
    }

    @Test
    void rejectsMissingOrMalformedHeader() throws Exception {
        assertThat(verifier.verify(null)).isFalse();
        assertThat(verifier.verify("")).isFalse();
        assertThat(verifier.verify("Bearer ")).isFalse();
        assertThat(verifier.verify("Basic abc")).isFalse();
        assertThat(verifier.verify("Bearer not-a-jwt")).isFalse();
    }
}
