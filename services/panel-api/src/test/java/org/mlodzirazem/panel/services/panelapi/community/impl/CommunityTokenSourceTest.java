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

package org.mlodzirazem.panel.services.panelapi.community.impl;

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.community.CommunityBackendException;
import org.mlodzirazem.panel.services.panelapi.community.CommunityProperties;
import org.mlodzirazem.panel.services.panelapi.directory.api.GoogleDelegatedToken;
import org.mlodzirazem.panel.services.panelapi.directory.api.GoogleServiceToken;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CommunityTokenSourceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-05T10:00:00Z"), ZoneOffset.UTC);

    private static CommunityProperties properties(String credentialsFile, String delegatedUser) {
        return new CommunityProperties("google", "disabled", null, null, null, credentialsFile, delegatedUser, null, false, 0);
    }

    private static GoogleServiceToken service(boolean configured) {
        return new GoogleServiceToken() {
            @Override
            public boolean configured() {
                return configured;
            }

            @Override
            public String bearer(String scope) {
                return "app:" + scope;
            }
        };
    }

    private static GoogleDelegatedToken delegatedToken(boolean configured) {
        return new GoogleDelegatedToken() {
            @Override
            public boolean configured() {
                return configured;
            }

            @Override
            public String bearer(String subject, String scope) {
                return subject + ":" + scope;
            }
        };
    }

    @Test
    void withoutAKeyFileTheApplicationTokenIsUsed() {
        AccessTokenSource source = CommunityConfiguration.tokens(properties(null, null), CLOCK, service(true),
            delegatedToken(true));

        assertThat(source.delegated()).isFalse();
        assertThat(source.bearer("scope")).isEqualTo("app:scope");
    }

    @Test
    void aDelegatedUserWithoutAKeyFileUsesTheDelegatedToken() {
        AccessTokenSource source = CommunityConfiguration.tokens(properties("", " bot@mlodzirazem.org "), CLOCK,
            service(true), delegatedToken(true));

        assertThat(source.delegated()).isTrue();
        assertThat(source.bearer("scope")).isEqualTo("bot@mlodzirazem.org:scope");
    }

    @Test
    void anUnconfiguredServiceAccountIsRejected() {
        assertThatThrownBy(() -> CommunityConfiguration.tokens(properties(null, null), CLOCK, service(false), null))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> CommunityConfiguration.tokens(properties(null, "bot@mlodzirazem.org"), CLOCK, service(true),
            delegatedToken(false))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aTokenFailureSurfacesAsABackendException() {
        GoogleServiceToken failing = new GoogleServiceToken() {
            @Override
            public boolean configured() {
                return true;
            }

            @Override
            public String bearer(String scope) {
                throw new IllegalStateException("TOKEN_FAILED");
            }
        };
        AccessTokenSource source = CommunityConfiguration.tokens(properties(null, null), CLOCK, failing, null);

        assertThatThrownBy(() -> source.bearer("scope")).isInstanceOf(CommunityBackendException.class);
    }
}
