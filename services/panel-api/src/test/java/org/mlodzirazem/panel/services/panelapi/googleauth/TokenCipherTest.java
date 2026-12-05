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

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TokenCipherTest {
    private static byte[] key(int fill) {
        byte[] key = new byte[32];
        Arrays.fill(key, (byte) fill);
        return key;
    }

    @Test
    void roundTripsAndUsesAFreshNonce() {
        TokenCipher cipher = new TokenCipher(Map.of(1, key(7)), 1);

        TokenCipher.Sealed first = cipher.seal(42, "refresh-secret");
        TokenCipher.Sealed second = cipher.seal(42, "refresh-secret");

        assertThat(first.nonce()).hasSize(12).isNotEqualTo(second.nonce());
        assertThat(first.ciphertext()).isNotEqualTo(second.ciphertext());
        assertThat(new String(first.ciphertext())).doesNotContain("refresh-secret");
        assertThat(cipher.open(42, first.ciphertext(), first.nonce(), first.keyVersion())).isEqualTo("refresh-secret");
    }

    @Test
    void ciphertextIsBoundToTheMember() {
        TokenCipher cipher = new TokenCipher(Map.of(1, key(7)), 1);
        TokenCipher.Sealed sealed = cipher.seal(42, "refresh-secret");

        assertThatThrownBy(() -> cipher.open(43, sealed.ciphertext(), sealed.nonce(), 1))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("TOKEN_DECRYPTION_FAILED");
    }

    @Test
    void tamperedCiphertextAndWrongKeyAreRejected() {
        TokenCipher cipher = new TokenCipher(Map.of(1, key(7)), 1);
        TokenCipher other = new TokenCipher(Map.of(1, key(8)), 1);
        TokenCipher.Sealed sealed = cipher.seal(1, "refresh-secret");
        byte[] tampered = sealed.ciphertext().clone();
        tampered[0] ^= 1;

        assertThatThrownBy(() -> cipher.open(1, tampered, sealed.nonce(), 1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> other.open(1, sealed.ciphertext(), sealed.nonce(), 1))
            .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void oldKeyVersionsStillOpenAfterRotation() {
        TokenCipher v1 = new TokenCipher(Map.of(1, key(7)), 1);
        TokenCipher.Sealed sealed = v1.seal(5, "refresh-secret");
        TokenCipher v2 = new TokenCipher(Map.of(1, key(7), 2, key(9)), 2);

        assertThat(v2.open(5, sealed.ciphertext(), sealed.nonce(), sealed.keyVersion())).isEqualTo("refresh-secret");
        assertThat(v2.seal(5, "x").keyVersion()).isEqualTo(2);
    }

    @Test
    void toStringNeverRevealsMaterial() {
        TokenCipher.Sealed sealed = new TokenCipher(Map.of(1, key(7)), 1).seal(1, "refresh-secret");

        assertThat(sealed.toString()).isEqualTo("Sealed[redacted]");
    }
}
