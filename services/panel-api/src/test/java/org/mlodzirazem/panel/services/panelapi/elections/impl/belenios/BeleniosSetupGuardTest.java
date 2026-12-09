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
package org.mlodzirazem.panel.services.panelapi.elections.impl.belenios;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BeleniosSetupGuardTest {
    private static List<BeleniosSetupGuard.Code> codes(String fixture, int trustees, int threshold) {
        return BeleniosSetupGuard.check(BeleniosFixtures.json(fixture), trustees, threshold).stream()
            .map(BeleniosSetupGuard.Violation::code)
            .toList();
    }

    @Test
    void acceptsTwoOfThree() {
        assertThat(codes("trustees-threshold-2-of-3.json", 3, 2)).isEmpty();
    }

    @Test
    void acceptsTheServerKeyThatBeleniosAddsNextToTheThresholdSet() {
        assertThat(codes("trustees-server-mixed.json", 3, 2)).isEmpty();
    }

    @Test
    void rejectsTheServerKeyWithoutTheThresholdSet() throws Exception {
        JsonNode serverOnly = JsonMapper.builder().build()
            .readTree("[[\"Single\",{\"public_key\":\"pk1\",\"name\":\"server\"}]]");

        assertThat(BeleniosSetupGuard.check(serverOnly, 3, 2)).extracting(BeleniosSetupGuard.Violation::code)
            .contains(BeleniosSetupGuard.Code.SERVER_TRUSTEE, BeleniosSetupGuard.Code.NO_THRESHOLD_MODE);
    }

    @Test
    void rejectsTwoServerKeys() throws Exception {
        String server = "[\"Single\",{\"public_key\":\"pk1\",\"name\":\"server\"}]";
        JsonNode mixed = BeleniosFixtures.json("trustees-server-mixed.json");
        JsonNode twice = JsonMapper.builder().build().readTree("[" + server + "," + mixed.get(1).toString() + ","
            + server + "]");

        assertThat(BeleniosSetupGuard.check(twice, 3, 2)).extracting(BeleniosSetupGuard.Violation::code)
            .containsExactly(BeleniosSetupGuard.Code.SERVER_TRUSTEE);
    }

    @Test
    void rejectsServerNamedThresholdKey() {
        assertThat(codes("trustees-server-in-threshold.json", 3, 2)).containsExactly(BeleniosSetupGuard.Code.SERVER_TRUSTEE);
    }

    @Test
    void rejectsBasicMode() {
        assertThat(codes("trustees-basic.json", 3, 2))
            .contains(BeleniosSetupGuard.Code.BASIC_TRUSTEE_PRESENT, BeleniosSetupGuard.Code.NO_THRESHOLD_MODE);
    }

    @Test
    void rejectsWrongThreshold() {
        assertThat(codes("trustees-threshold-wrong-threshold.json", 3, 2))
            .containsExactly(BeleniosSetupGuard.Code.THRESHOLD_MISMATCH);
    }

    @Test
    void rejectsWrongKeyCount() {
        assertThat(codes("trustees-threshold-two-keys.json", 3, 2)).containsExactly(BeleniosSetupGuard.Code.KEY_COUNT_MISMATCH);
    }

    @Test
    void rejectsMalformedInput() {
        JsonNode empty = BeleniosFixtures.json("login.json");

        assertThat(BeleniosSetupGuard.check(empty, 3, 2)).extracting(BeleniosSetupGuard.Violation::code)
            .containsExactly(BeleniosSetupGuard.Code.INVALID_STRUCTURE);
    }

    @Test
    void violationMessagesCarryNoKeyMaterial() {
        assertThat(BeleniosSetupGuard.check(BeleniosFixtures.json("trustees-server-mixed.json"), 2, 1))
            .allSatisfy(violation -> assertThat(violation.message()).doesNotContain("pk"));
    }
}
