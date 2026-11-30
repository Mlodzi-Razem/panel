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

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.jspecify.annotations.Nullable;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

/** RS256 with the service account's PKCS#8 key from a Kubernetes Secret: the fallback when federation is not set up. */
public class PrivateKeyJwtSigner implements GoogleJwtSigner {
    private final String pem;
    private @Nullable PrivateKey key;

    public PrivateKeyJwtSigner(String pem) {
        this.pem = pem;
    }

    @Override
    public boolean configured() {
        return !pem.isBlank();
    }

    @Override
    public String sign(JWTClaimsSet claims) {
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).type(JOSEObjectType.JWT).build(), claims);
            jwt.sign(new RSASSASigner(key()));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new GoogleDirectoryException(GoogleDirectoryException.Code.KEY_UNREADABLE);
        }
    }

    private synchronized PrivateKey key() {
        if (key == null) {
            key = parse(pem);
        }

        return key;
    }

    private static PrivateKey parse(String pem) {
        try {
            String body = pem.replaceAll("(?s)-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----", "")
                             .replace("\\n", "")
                             .replaceAll("\\s", "");
            PrivateKey key = KeyFactory.getInstance("RSA")
                .generatePrivate(new PKCS8EncodedKeySpec(Base64.getMimeDecoder().decode(body)));

            if (!(key instanceof RSAPrivateKey)) {
                throw new GoogleDirectoryException(GoogleDirectoryException.Code.KEY_UNREADABLE);
            }

            return key;
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new GoogleDirectoryException(GoogleDirectoryException.Code.KEY_UNREADABLE);
        }
    }
}
