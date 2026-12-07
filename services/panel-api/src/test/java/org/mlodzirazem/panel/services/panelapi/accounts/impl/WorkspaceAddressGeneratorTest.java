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

package org.mlodzirazem.panel.services.panelapi.accounts.impl;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class WorkspaceAddressGeneratorTest {
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Zażółć|zazolc",
        "Łukasz|lukasz",
        "Żółć-Nowak|zolc-nowak",
        "Anna Maria|anna-maria",
        "  Jan   Paweł  |jan-pawel",
        "Ślązak|slazak",
        "O'Brien|obrien",
        "Müller|muller",
        "Ørsted|orsted",
        "Gęśla–Ćma|gesla-cma",
        "Ala_Ola|ala-ola"
    })
    void transliteratesAndKeepsOnlyLettersDigitsAndHyphens(String raw, String expected) {
        assertThat(WorkspaceAddressGenerator.part(raw)).isEqualTo(expected);
    }

    @Test
    void joinsTheNamesWithADot() {
        assertThat(WorkspaceAddressGenerator.localPart("Zażółć", "Gęślą", 0)).contains("zazolc.gesla");
        assertThat(WorkspaceAddressGenerator.address("Jan", "Kowalski-Nowak", 0, "mlodzirazem.org"))
            .contains("jan.kowalski-nowak@mlodzirazem.org");
        assertThat(WorkspaceAddressGenerator.address("Jan Maria", "Nowak Kowalski", 0, "mlodzirazem.org"))
            .contains("jan-maria.nowak-kowalski@mlodzirazem.org");
    }

    @Test
    void numbersTheCollisionsFromOne() {
        assertThat(WorkspaceAddressGenerator.localPart("Jan", "Kowalski", 1)).contains("jan.1.kowalski");
        assertThat(WorkspaceAddressGenerator.localPart("Jan", "Kowalski", 2)).contains("jan.2.kowalski");
        assertThat(WorkspaceAddressGenerator.localPart("Jan", "Kowalski", 3)).contains("jan.3.kowalski");
    }

    @Test
    void producesNothingWhenAPartHasNoLatinLetters() {
        assertThat(WorkspaceAddressGenerator.localPart("李", "Kowalski", 0)).isEmpty();
        assertThat(WorkspaceAddressGenerator.localPart("Jan", "---", 0)).isEmpty();
        assertThat(WorkspaceAddressGenerator.localPart("Jan", "Kowalski", -1)).isEmpty();
    }

    @Test
    void neverExceedsTheLocalPartLimitAndUsesOnlyAllowedCharacters() {
        String longName = "A".repeat(80);
        String local = WorkspaceAddressGenerator.localPart(longName, longName + "-" + longName, 99).orElseThrow();

        assertThat(local.length()).isLessThanOrEqualTo(64);
        assertThat(local).matches("[a-z0-9.-]+");
        assertThat(local).doesNotStartWith("-").doesNotContain("-.", ".-");
    }
}
