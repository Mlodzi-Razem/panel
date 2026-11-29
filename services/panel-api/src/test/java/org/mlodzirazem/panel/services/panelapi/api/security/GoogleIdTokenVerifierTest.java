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

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

class GoogleIdTokenVerifierTest {
    private static final String CLIENT = "panel-client.example";
    private static final String SUB = "110000000000000000001";
    private static KeyPair keys;
    private static KeyPair otherKeys;

    private final IdentityProperties.Google properties = new IdentityProperties.Google(
        CLIENT, "mlodzirazem.org", "https://keys.example/certs", List.of("https://accounts.google.com", "accounts.google.com"), false);
    private final GoogleIdTokenVerifier verifier = new GoogleIdTokenVerifier(
        NimbusJwtDecoder.withPublicKey((RSAPublicKey) keys.getPublic()).signatureAlgorithm(SignatureAlgorithm.RS256).build(),
        properties);

    @BeforeAll
    static void generateKeys() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keys = generator.generateKeyPair();
        otherKeys = generator.generateKeyPair();
    }

    @Test
    void acceptsAValidTokenOfTheWorkspaceDomain() throws Exception {
        var verified = verifier.verify(token(keys, c -> { }), SUB);

        assertThat(verified).isPresent();
        assertThat(verified.get().email()).isEqualTo("test.user@mlodzirazem.org");
        assertThat(verified.get().toString()).doesNotContain("mlodzirazem");
    }

    @Test
    void acceptsTheBareIssuerGoogleAlsoUses() throws Exception {
        assertThat(verifier.verify(token(keys, c -> c.issuer("accounts.google.com")), SUB)).isPresent();
    }

    @Test
    void rejectsEveryDeviation() throws Exception {
        assertThat(verifier.verify(token(otherKeys, c -> { }), SUB)).as("signature").isEmpty();
        assertThat(verifier.verify(token(keys, c -> c.issuer("https://evil.example")), SUB)).as("issuer").isEmpty();
        assertThat(verifier.verify(token(keys, c -> c.audience("another-client")), SUB)).as("audience").isEmpty();
        assertThat(verifier.verify(token(keys, c -> c.expirationTime(Date.from(Instant.now().minusSeconds(600)))), SUB))
            .as("expired").isEmpty();
        assertThat(verifier.verify(token(keys, c -> c.claim("hd", "other.example")), SUB)).as("hd").isEmpty();
        assertThat(verifier.verify(token(keys, c -> c.claim("hd", null)), SUB)).as("no hd").isEmpty();
        assertThat(verifier.verify(token(keys, c -> c.claim("email", "x@other.example")), SUB)).as("email domain").isEmpty();
        assertThat(verifier.verify(token(keys, c -> c.claim("email_verified", false)), SUB)).as("unverified").isEmpty();
        assertThat(verifier.verify(token(keys, c -> { }), "999")).as("subject differs").isEmpty();
        assertThat(verifier.verify("not-a-jwt", SUB)).isEmpty();
        assertThat(verifier.verify(null, SUB)).isEmpty();
        assertThat(verifier.verify(" ", SUB)).isEmpty();
    }

    private static String token(KeyPair signer, Consumer<JWTClaimsSet.Builder> customize) throws Exception {
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
            .issuer("https://accounts.google.com")
            .audience(CLIENT)
            .subject(SUB)
            .issueTime(new Date())
            .expirationTime(Date.from(Instant.now().plusSeconds(3600)))
            .claim("email", "test.user@mlodzirazem.org")
            .claim("email_verified", true)
            .claim("hd", "mlodzirazem.org");
        customize.accept(claims);

        SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims.build());
        jwt.sign(new RSASSASigner(signer.getPrivate()));
        return jwt.serialize();
    }
}
