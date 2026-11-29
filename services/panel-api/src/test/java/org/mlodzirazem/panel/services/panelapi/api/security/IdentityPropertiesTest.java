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

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IdentityPropertiesTest {
    private static IdentityProperties.Google google(String clientId) {
        return new IdentityProperties.Google(clientId, "mlodzirazem.org", "https://keys.example", List.of(), false);
    }

    @Test
    void entraIsTheDefaultAndBlankMeansEntra() {
        assertThat(new IdentityProperties("entra", google("")).googleMode()).isFalse();
        assertThat(new IdentityProperties("  ", google("")).provider()).isEqualTo("entra");
    }

    @Test
    void googleNeedsTheClientId() {
        assertThat(new IdentityProperties("Google", google("client")).googleMode()).isTrue();
        assertThatThrownBy(() -> new IdentityProperties("google", google(" "))).isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("PANEL_GOOGLE_CLIENT_ID");
    }

    @Test
    void unknownProvidersAreRefused() {
        assertThatThrownBy(() -> new IdentityProperties("okta", google("c"))).isInstanceOf(IllegalStateException.class);
    }
}
