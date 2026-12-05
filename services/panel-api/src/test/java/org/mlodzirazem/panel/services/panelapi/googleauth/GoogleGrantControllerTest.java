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

package org.mlodzirazem.panel.services.panelapi.googleauth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.ApiException;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.Caller;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.CallerResolver;
import org.mlodzirazem.panel.services.panelapi.api.v1.me.GoogleGrantController;
import org.mlodzirazem.panel.services.panelapi.api.v1.me.GoogleGrantRequest;
import org.mlodzirazem.panel.services.panelapi.api.v1.me.GoogleGrantResponse;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.core.user.IdentityProvider;
import org.mlodzirazem.panel.services.panelapi.core.user.UserAuthInfo;
import org.mlodzirazem.panel.services.panelapi.core.user.UserAuthInfoResolver;
import org.mlodzirazem.panel.services.panelapi.members.EffectivePermissions;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GoogleGrantControllerTest {
    private final CallerResolver callers = mock(CallerResolver.class);
    private final UserAuthInfoResolver userInfo = mock(UserAuthInfoResolver.class);
    private final GoogleGrants grants = mock(GoogleGrants.class);
    private final GoogleGrantController controller = new GoogleGrantController(callers, userInfo, grants);
    private TMember member;

    @BeforeEach
    void setUp() {
        member = new TMember();
        member.setId(7L);
        member.setDomainEmail("ala.kot@mlodzirazem.org");
        when(callers.require()).thenReturn(new Caller(member, mock(EffectivePermissions.class)));
        when(grants.enabled()).thenReturn(true);
    }

    private void caller(String verifiedEmail) {
        when(userInfo.resolve()).thenReturn(Optional.of(new UserAuthInfo("sub-7", "ala.kot@mlodzirazem.org", "Ala",
            IdentityProvider.GOOGLE, verifiedEmail)));
    }

    @Test
    void putStoresTheGrantForTheVerifiedOwner() {
        caller("Ala.Kot@mlodzirazem.org");
        when(grants.connect(eq(7L), eq("sub-7"), eq("ala.kot@mlodzirazem.org"), eq("rt"), anyCollection()))
            .thenReturn(Optional.of(new GoogleGrantView(GrantStatus.CONNECTED, List.of(GoogleScopes.GMAIL_MODIFY),
                Instant.parse("2026-12-01T10:00:00Z"))));

        GoogleGrantResponse response = controller.put(new GoogleGrantRequest("rt",
            List.of(GoogleScopes.GMAIL_MODIFY, "https://example.org/unknown")));

        assertThat(response.status()).isEqualTo("CONNECTED");
        verify(grants).connect(7L, "sub-7", "ala.kot@mlodzirazem.org", "rt", java.util.Set.of(GoogleScopes.GMAIL_MODIFY));
    }

    @Test
    void putWithoutAVerifiedIdTokenIsForbidden() {
        caller(null);

        assertThatThrownBy(() -> controller.put(new GoogleGrantRequest("rt", List.of())))
            .isInstanceOf(ForbiddenException.class);
        verify(grants, never()).connect(anyLong(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void putWithAnotherMembersAddressIsForbidden() {
        caller("someone.else@mlodzirazem.org");

        assertThatThrownBy(() -> controller.put(new GoogleGrantRequest("rt", List.of())))
            .isInstanceOf(ForbiddenException.class);
        verify(grants, never()).connect(anyLong(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void putRejectsABlankTokenAndAGoogleRefusal() {
        caller("ala.kot@mlodzirazem.org");

        assertThatThrownBy(() -> controller.put(new GoogleGrantRequest(" ", List.of())))
            .isInstanceOf(ApiException.class);

        when(grants.connect(anyLong(), anyString(), anyString(), anyString(), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> controller.put(new GoogleGrantRequest("rt", List.of())))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("GOOGLE_GRANT_INVALID"));
    }

    @Test
    void putIsNotFoundWhenDisabled() {
        when(grants.enabled()).thenReturn(false);

        assertThatThrownBy(() -> controller.put(new GoogleGrantRequest("rt", List.of())))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void getAndDeleteUseTheCallersOwnMember() {
        when(grants.view(7L)).thenReturn(GoogleGrantView.MISSING);

        assertThat(controller.get().status()).isEqualTo("MISSING");
        controller.delete();

        verify(grants).revoke(7L);
    }

    @Test
    void requestToStringIsRedacted() {
        assertThat(new GoogleGrantRequest("secret-token", List.of()).toString()).doesNotContain("secret-token");
    }
}
