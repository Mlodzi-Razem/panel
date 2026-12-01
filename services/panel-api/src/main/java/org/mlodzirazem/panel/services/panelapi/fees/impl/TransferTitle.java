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

package org.mlodzirazem.panel.services.panelapi.fees.impl;

import java.text.Normalizer;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TransferTitle {
    private static final String ASSOCIATION = "STOWARZYSZENIEMLODZIRAZEM";
    private static final Pattern TEMPLATE = Pattern.compile(
        "(\\d{6})(?:@MLODZIRAZEMORG)?SKLADKACZLONKOWSKA([A-Z0-9@]*)");
    private static final Pattern NUMBER = Pattern.compile("(?<!\\d)\\d{6}(?!\\d)");

    private TransferTitle() {
    }

    static Optional<String> templateNumber(String title) {
        Matcher matcher = TEMPLATE.matcher(compact(title));

        return matcher.matches() && ASSOCIATION.startsWith(matcher.group(2))
            ? Optional.of(matcher.group(1))
            : Optional.empty();
    }

    static Set<String> numbersNamed(String title) {
        Set<String> numbers = new LinkedHashSet<>();
        Matcher matcher = NUMBER.matcher(title);

        while (matcher.find()) {
            numbers.add(matcher.group());
        }

        return numbers;
    }

    private static String compact(String title) {
        return Normalizer.normalize(title.toUpperCase(Locale.ROOT).replace('Ł', 'L'), Normalizer.Form.NFD)
                         .replaceAll("[^A-Z0-9@]", "");
    }
}
