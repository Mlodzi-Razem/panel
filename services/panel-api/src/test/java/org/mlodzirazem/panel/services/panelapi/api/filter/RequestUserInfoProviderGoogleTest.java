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

package org.mlodzirazem.panel.services.panelapi.api.filter;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.api.security.GoogleIdTokenVerifier;
import org.mlodzirazem.panel.services.panelapi.core.user.IdentityProvider;
import org.mlodzirazem.panel.services.panelapi.core.user.UserAuthInfo;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RequestUserInfoProviderGoogleTest {
    private final GoogleIdTokenVerifier verifier = mock(GoogleIdTokenVerifier.class);

    @SuppressWarnings("unchecked")
    private RequestUserInfoProvider provider() {
        ObjectProvider<GoogleIdTokenVerifier> objectProvider = mock(ObjectProvider.class);
        when(objectProvider.getIfAvailable()).thenReturn(verifier);
        return new RequestUserInfoProvider(objectProvider);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void aVerifiedIdTokenYieldsTheVerifiedEmail() {
        when(verifier.verify("ID-TOKEN", "SUB")).thenReturn(Optional.of(new GoogleIdTokenVerifier.Verified("SUB", "a.b@mlodzirazem.org", "mlodzirazem.org")));
        authenticate(Map.of("sub", "SUB", "idp", "google", "email", "reported@example.org", "idt", "ID-TOKEN"));

        UserAuthInfo info = provider().resolve().orElseThrow();

        assertThat(info.verifiedEmail()).isEqualTo("a.b@mlodzirazem.org");
        assertThat(info.email()).isEqualTo("reported@example.org");
    }

    @Test
    void aRejectedOrMissingIdTokenLeavesNothingVerified() {
        when(verifier.verify(any(), eq("SUB"))).thenReturn(Optional.empty());
        authenticate(Map.of("sub", "SUB", "idp", "google", "idt", "BAD"));
        assertThat(provider().resolve().orElseThrow().verifiedEmail()).isNull();

        authenticate(Map.of("sub", "SUB", "idp", "google"));
        assertThat(provider().resolve().orElseThrow().verifiedEmail()).isNull();
    }

    @Test
    void entraSignInsNeverReachTheGoogleVerifier() {
        authenticate(Map.of("sub", "OID", "idp", "entra", "idt", "TOKEN"));

        UserAuthInfo info = provider().resolve().orElseThrow();

        assertThat(info.provider()).isEqualTo(IdentityProvider.ENTRA);
        assertThat(info.verifiedEmail()).isNull();
        verify(verifier, never()).verify(any(), any());
    }

    private static void authenticate(Map<String, Object> claims) {
        Jwt jwt = new Jwt("token", Instant.now(), Instant.now().plusSeconds(60), Map.of("alg", "HS256"), claims);
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, AuthorityUtils.NO_AUTHORITIES));
    }
}
