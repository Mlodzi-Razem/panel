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

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Map;

class TokenCipher {
    static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;

    record Sealed(byte[] ciphertext, byte[] nonce, int keyVersion) {
        @Override
        public String toString() {
            return "Sealed[redacted]";
        }
    }

    private final Map<Integer, byte[]> keys;
    private final int currentVersion;
    private final SecureRandom random = new SecureRandom();

    TokenCipher(Map<Integer, byte[]> keys, int currentVersion) {
        this.keys = Map.copyOf(keys);
        this.currentVersion = currentVersion;
    }

    Sealed seal(long memberId, String plaintext) {
        byte[] key = keys.get(currentVersion);

        if (key == null) {
            throw new IllegalStateException("TOKEN_KEY_MISSING");
        }

        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);

        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(aad(memberId));

            return new Sealed(cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8)), nonce, currentVersion);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("TOKEN_ENCRYPTION_FAILED");
        }
    }

    String open(long memberId, byte[] ciphertext, byte[] nonce, int keyVersion) {
        byte[] key = keys.get(keyVersion);

        if (key == null) {
            throw new IllegalStateException("TOKEN_KEY_MISSING");
        }

        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
            cipher.updateAAD(aad(memberId));

            return new String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("TOKEN_DECRYPTION_FAILED");
        }
    }

    private static byte[] aad(long memberId) {
        return Long.toString(memberId).getBytes(StandardCharsets.US_ASCII);
    }
}
