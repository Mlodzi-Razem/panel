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

import java.util.Base64;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GoogleOAuthPropertiesTest {
    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    @Test
    void disabledNeedsNothingAndKeepsGoogleDefaults() {
        GoogleOAuthProperties properties = new GoogleOAuthProperties(false, "", Map.of(), 1,
            "https://oauth2.googleapis.com/token", "https://oauth2.googleapis.com/revoke");

        assertThat(properties.enabled()).isFalse();
        assertThat(properties.tokenUrl()).isEqualTo("https://oauth2.googleapis.com/token");
    }

    @Test
    void enabledRequiresSecretAndCurrentKey() {
        assertThatThrownBy(() -> new GoogleOAuthProperties(true, "", Map.of(1, KEY), 1, "u", "r"))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new GoogleOAuthProperties(true, "s", Map.of(2, KEY), 1, "u", "r"))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new GoogleOAuthProperties(true, "s", Map.of(1, "c2hvcnQ="), 1, "u", "r"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageNotContaining("c2hvcnQ=");
        assertThat(new GoogleOAuthProperties(true, "s", Map.of(1, KEY), 1, "u", "r").enabled()).isTrue();
    }
}
