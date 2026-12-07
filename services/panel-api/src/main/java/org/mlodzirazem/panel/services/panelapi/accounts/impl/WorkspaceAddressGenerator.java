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

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

final class WorkspaceAddressGenerator {
    static final int MAX_PART_LENGTH = 28;

    private static final Map<Character, String> LETTERS = Map.ofEntries(
        Map.entry('ł', "l"),
        Map.entry('đ', "d"),
        Map.entry('ð', "d"),
        Map.entry('ø', "o"),
        Map.entry('ß', "ss"),
        Map.entry('æ', "ae"),
        Map.entry('œ', "oe"),
        Map.entry('þ', "th"),
        Map.entry('ı', "i"));

    private WorkspaceAddressGenerator() {
    }

    static String part(String raw) {
        StringBuilder mapped = new StringBuilder();

        for (char c : raw.strip().toLowerCase(Locale.ROOT).toCharArray()) {
            mapped.append(LETTERS.getOrDefault(c, String.valueOf(c)));
        }

        String plain = Normalizer.normalize(mapped, Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "")
            .replaceAll("['’`]", "")
            .replaceAll("[\\u2010-\\u2015]", "-")
            .replaceAll("[\\s_]+", "-")
            .replaceAll("[^a-z0-9-]", "")
            .replaceAll("-{2,}", "-")
            .replaceAll("^-+", "");

        if (plain.length() > MAX_PART_LENGTH) {
            plain = plain.substring(0, MAX_PART_LENGTH);
        }

        return plain.replaceAll("-+$", "");
    }

    static Optional<String> localPart(String first, String last, int index) {
        String given = part(first);
        String family = part(last);

        if (given.isEmpty() || family.isEmpty() || index < 0) {
            return Optional.empty();
        }

        return Optional.of(index == 0 ? given + "." + family : given + "." + index + "." + family);
    }

    static Optional<String> address(String first, String last, int index, String domain) {
        return localPart(first, last, index).map(local -> local + "@" + domain);
    }
}
