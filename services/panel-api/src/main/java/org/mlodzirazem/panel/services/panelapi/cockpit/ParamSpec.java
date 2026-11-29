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

package org.mlodzirazem.panel.services.panelapi.cockpit;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * One parameter of a widget. Values travel as strings (query string and layout alike): ENUM is one of {@code values},
 * INT lies between {@code min} and {@code max}, IDS is a comma-separated list of positive ids, ID is one positive id.
 */
public record ParamSpec(
    String name,
    Type type,
    boolean required,
    List<String> values,
    @Nullable String defaultValue,
    @Nullable Integer min,
    @Nullable Integer max
) {
    public enum Type {ENUM, INT, IDS, ID}

    public ParamSpec {
        values = List.copyOf(values);
    }

    public static ParamSpec enumOf(String name, boolean required, @Nullable String defaultValue, String... values) {
        return new ParamSpec(name, Type.ENUM, required, List.of(values), defaultValue, null, null);
    }

    public static ParamSpec intOf(String name, int defaultValue, int min, int max) {
        return new ParamSpec(name, Type.INT, false, List.of(), String.valueOf(defaultValue), min, max);
    }

    public static ParamSpec ids(String name) {
        return new ParamSpec(name, Type.IDS, false, List.of(), null, null, null);
    }

    public static ParamSpec id(String name) {
        return new ParamSpec(name, Type.ID, false, List.of(), null, null, null);
    }
}
