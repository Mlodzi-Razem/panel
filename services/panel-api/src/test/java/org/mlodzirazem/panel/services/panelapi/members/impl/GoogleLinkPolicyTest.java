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

package org.mlodzirazem.panel.services.panelapi.members.impl;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GoogleLinkPolicyTest {
    @Test
    void anAddressWithoutANumberSegmentDemandsNothing() {
        assertThat(DefaultCurrentMemberResolver.numberInLocalPartMatches("jan.kowalski@mlodzirazem.org", "205")).isTrue();
        assertThat(DefaultCurrentMemberResolver.numberInLocalPartMatches("jan.kowalski@mlodzirazem.org", null)).isTrue();
    }

    @Test
    void theNumberSegmentMustBeTheMembersOwn() {
        assertThat(DefaultCurrentMemberResolver.numberInLocalPartMatches("jan.000205.kowalski@mlodzirazem.org", "205")).isTrue();
        assertThat(DefaultCurrentMemberResolver.numberInLocalPartMatches("jan.000206.kowalski@mlodzirazem.org", "205")).isFalse();
        assertThat(DefaultCurrentMemberResolver.numberInLocalPartMatches("jan.000205.kowalski@mlodzirazem.org", null)).isFalse();
        assertThat(DefaultCurrentMemberResolver.numberInLocalPartMatches("000205@mlodzirazem.org", "205")).isTrue();
    }
}
