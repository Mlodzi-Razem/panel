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
import org.mlodzirazem.panel.services.panelapi.core.error.InvalidInputException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The widgets a dashboard may hold and the rules of a valid layout. The API serves this catalog to the front end and
 * validates every saved layout and every data request against it, so a stored tile can always be drawn.
 */
public final class WidgetCatalog {
    public static final int GRID_COLUMNS = 12;
    public static final int MAX_ROWS = 200;
    public static final int MAX_TILES = 40;
    public static final int MAX_TILE_HEIGHT = 12;
    public static final int MAX_TITLE_LENGTH = 80;
    public static final int MAX_IDS = 20;

    static final Pattern TILE_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    public static final List<String> RANGES = List.of("LAST_30_DAYS", "LAST_3_MONTHS", "LAST_6_MONTHS",
        "LAST_12_MONTHS", "THIS_YEAR", "PREVIOUS_YEAR", "ALL");
    public static final List<String> GRANULARITIES = List.of("MONTH", "QUARTER", "YEAR");
    public static final List<String> METRICS = List.of("BALANCE", "INCOME", "EXPENSE", "NET", "COLLECTION_RATE",
        "ARREARS_AMOUNT", "MISSING_DOCUMENTS", "KSEF_DOCUMENTS");

    /** The stat metrics that show the ledger (bank, cash, documents) and so need global FEES_READ. */
    static final List<String> LEDGER_METRICS = List.of("BALANCE", "INCOME", "EXPENSE", "NET", "MISSING_DOCUMENTS",
        "KSEF_DOCUMENTS");

    private static final String[] RANGE_VALUES = RANGES.toArray(String[]::new);
    private static final String[] GRANULARITY_VALUES = GRANULARITIES.toArray(String[]::new);

    private static final List<WidgetSpec> SPECS = List.of(
        new WidgetSpec("stat", List.of(
            ParamSpec.enumOf("metric", true, null, METRICS.toArray(String[]::new)),
            ParamSpec.enumOf("range", false, "LAST_12_MONTHS", RANGE_VALUES),
            ParamSpec.id("districtId")), 3, 2, false),
        new WidgetSpec("timeseries", List.of(
            ParamSpec.enumOf("series", true, null, "BALANCE", "BANK_BALANCE", "INCOME", "EXPENSE", "NET"),
            ParamSpec.enumOf("style", false, "LINE", "LINE", "BARS"),
            ParamSpec.enumOf("granularity", false, "MONTH", GRANULARITY_VALUES),
            ParamSpec.enumOf("range", false, "LAST_12_MONTHS", RANGE_VALUES),
            ParamSpec.ids("categoryIds")), 6, 4, true),
        new WidgetSpec("byCategory", List.of(
            ParamSpec.enumOf("direction", false, "EXPENSE", "EXPENSE", "INCOME"),
            ParamSpec.enumOf("range", false, "LAST_12_MONTHS", RANGE_VALUES),
            ParamSpec.intOf("limit", 8, 3, 20),
            ParamSpec.ids("categoryIds")), 6, 4, true),
        new WidgetSpec("table", List.of(
            ParamSpec.enumOf("dataset", true, null, "LARGEST_EXPENSES", "DOCUMENTS"),
            ParamSpec.enumOf("range", false, "LAST_12_MONTHS", RANGE_VALUES),
            ParamSpec.intOf("limit", 10, 3, 25),
            ParamSpec.ids("categoryIds"),
            ParamSpec.enumOf("source", false, null, "MANUAL", "IMPORT", "KSEF")), 6, 4, true),
        new WidgetSpec("collection", List.of(
            ParamSpec.enumOf("range", false, "LAST_12_MONTHS", RANGE_VALUES),
            ParamSpec.enumOf("granularity", false, "MONTH", GRANULARITY_VALUES),
            ParamSpec.id("districtId")), 6, 4, false),
        new WidgetSpec("arrearsByDistrict", List.of(
            ParamSpec.intOf("limit", 10, 3, 30)), 6, 4, false),
        new WidgetSpec("documentsMissing", List.of(
            ParamSpec.enumOf("range", false, "LAST_12_MONTHS", RANGE_VALUES),
            ParamSpec.intOf("limit", 10, 3, 25),
            ParamSpec.ids("categoryIds")), 6, 4, true));

    private WidgetCatalog() {
    }

    public static List<WidgetSpec> widgets() {
        return SPECS;
    }

    /**
     * The catalog as the given reader may use it: a reader without global FEES_READ gets no ledger widgets and, in
     * the stat widget, only the fee metrics.
     */
    public static List<WidgetSpec> widgetsFor(CockpitScope scope) {
        if (scope.global()) {
            return SPECS;
        }

        return SPECS.stream().filter(s -> !s.globalOnly()).map(WidgetCatalog::districtView).toList();
    }

    private static WidgetSpec districtView(WidgetSpec spec) {
        if (!spec.type().equals("stat")) {
            return spec;
        }

        List<ParamSpec> params = spec.params().stream().map(p -> p.name().equals("metric")
            ? new ParamSpec(p.name(), p.type(), p.required(),
            p.values().stream().filter(v -> !LEDGER_METRICS.contains(v)).toList(), p.defaultValue(), p.min(), p.max())
            : p).toList();

        return new WidgetSpec(spec.type(), params, spec.defaultWidth(), spec.defaultHeight(), false);
    }

    /**
     * Whether a tile with these (validated) parameters shows ledger figures and so needs global FEES_READ: a widget
     * marked {@code globalOnly}, or a stat tile with a ledger metric.
     */
    public static boolean needsGlobal(WidgetSpec spec, Map<String, String> params) {
        return spec.globalOnly() || spec.type().equals("stat") && LEDGER_METRICS.contains(params.get("metric"));
    }

    public static @Nullable WidgetSpec find(String type) {
        return SPECS.stream().filter(s -> s.type().equals(type)).findFirst().orElse(null);
    }

    public static WidgetSpec require(String type) {
        WidgetSpec spec = find(type);

        if (spec == null) {
            throw invalid("TILE_WIDGET_UNKNOWN", "Unknown widget type");
        }

        return spec;
    }

    /**
     * Checks the parameters against the widget and returns them in canonical form (trimmed, ids sorted); unknown or
     * invalid parameters are refused, absent optional ones stay absent.
     */
    public static Map<String, String> validateParams(WidgetSpec spec, Map<String, String> raw) {
        Map<String, String> result = new LinkedHashMap<>();

        for (String name : raw.keySet()) {
            if (spec.param(name) == null) {
                throw invalid("TILE_PARAM_UNKNOWN", "Unknown parameter '" + name + "' of " + spec.type());
            }
        }

        for (ParamSpec param : spec.params()) {
            String value = raw.get(param.name());

            if (value == null || value.isBlank()) {
                if (param.required()) {
                    throw invalid("TILE_PARAM_REQUIRED", "Parameter '" + param.name() + "' of " + spec.type()
                        + " is required");
                }

                continue;
            }

            result.put(param.name(), canonical(spec, param, value.strip()));
        }

        return result;
    }

    /** {@link #validateParams} with the defaults of absent optional parameters filled in: what a data request uses. */
    public static Map<String, String> resolveParams(WidgetSpec spec, Map<String, String> raw) {
        Map<String, String> result = new LinkedHashMap<>(validateParams(spec, raw));

        for (ParamSpec param : spec.params()) {
            if (param.defaultValue() != null) {
                result.putIfAbsent(param.name(), param.defaultValue());
            }
        }

        return result;
    }

    /** Validates a layout against the whole catalog and returns its tiles with canonical parameters. */
    public static List<Tile> validateLayout(@Nullable List<Tile> layout) {
        return validateLayout(layout, CockpitScope.all());
    }

    /**
     * Validates a layout and returns its tiles with canonical parameters. A tile the reader may not draw (ledger
     * figures for a district reader, a district outside their own) is refused with {@code TILE_NOT_IN_SCOPE}.
     */
    public static List<Tile> validateLayout(@Nullable List<Tile> layout, CockpitScope scope) {
        if (layout == null) {
            throw invalid("LAYOUT_REQUIRED", "The layout is required");
        }

        if (layout.size() > MAX_TILES) {
            throw invalid("LAYOUT_TOO_MANY_TILES", "A dashboard holds at most " + MAX_TILES + " tiles");
        }

        List<Tile> result = new ArrayList<>();
        Map<String, Tile> ids = new LinkedHashMap<>();

        for (Tile tile : layout) {
            if (!TILE_ID.matcher(tile.id()).matches()) {
                throw invalid("TILE_ID_INVALID", "A tile id has 1-64 letters, digits, '-' or '_'");
            }

            if (ids.containsKey(tile.id())) {
                throw invalid("TILE_ID_DUPLICATE", "Duplicate tile id '" + tile.id() + "'");
            }

            WidgetSpec spec = require(tile.widget());
            String title = tile.title() == null || tile.title().isBlank() ? null : tile.title().strip();

            if (title != null && title.length() > MAX_TITLE_LENGTH) {
                throw invalid("TILE_TITLE_TOO_LONG", "A tile title has at most " + MAX_TITLE_LENGTH + " characters");
            }

            geometry(tile);
            Tile valid = new Tile(tile.id(), tile.widget(), title, validateParams(spec, tile.params()), tile.x(),
                tile.y(), tile.w(), tile.h());

            if (!scope.covers(spec, valid.params())) {
                throw invalid("TILE_NOT_IN_SCOPE", "Tile '" + valid.id() + "' shows figures the reader may not see");
            }

            for (Tile other : result) {
                if (overlap(valid, other)) {
                    throw invalid("TILE_OVERLAP", "Tiles '" + valid.id() + "' and '" + other.id() + "' overlap");
                }
            }

            ids.put(valid.id(), valid);
            result.add(valid);
        }

        return List.copyOf(result);
    }

    private static void geometry(Tile t) {
        boolean ok = t.x() >= 0 && t.w() >= 1 && t.x() + t.w() <= GRID_COLUMNS
            && t.y() >= 0 && t.y() < MAX_ROWS && t.h() >= 1 && t.h() <= MAX_TILE_HEIGHT;

        if (!ok) {
            throw invalid("TILE_GEOMETRY_INVALID", "Tile '" + t.id() + "' lies outside the " + GRID_COLUMNS
                + "-column grid");
        }
    }

    private static boolean overlap(Tile a, Tile b) {
        return a.x() < b.x() + b.w() && b.x() < a.x() + a.w() && a.y() < b.y() + b.h() && b.y() < a.y() + a.h();
    }

    private static String canonical(WidgetSpec spec, ParamSpec param, String value) {
        switch (param.type()) {
            case ENUM -> {
                if (!param.values().contains(value)) {
                    throw badParam(spec, param);
                }

                return value;
            }
            case INT -> {
                int number = parseInt(spec, param, value);

                if (number < param.min() || number > param.max()) {
                    throw badParam(spec, param);
                }

                return String.valueOf(number);
            }
            case ID -> {
                return String.valueOf(parseId(spec, param, value));
            }
            default -> {
                List<Long> ids = new ArrayList<>();

                for (String part : value.split(",")) {
                    long id = parseId(spec, param, part.strip());

                    if (!ids.contains(id)) {
                        ids.add(id);
                    }
                }

                if (ids.size() > MAX_IDS) {
                    throw badParam(spec, param);
                }

                ids.sort(Long::compare);
                return String.join(",", ids.stream().map(String::valueOf).toList());
            }
        }
    }

    private static int parseInt(WidgetSpec spec, ParamSpec param, String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw badParam(spec, param);
        }
    }

    private static long parseId(WidgetSpec spec, ParamSpec param, String value) {
        try {
            long id = Long.parseLong(value);

            if (id <= 0) {
                throw badParam(spec, param);
            }

            return id;
        } catch (NumberFormatException e) {
            throw badParam(spec, param);
        }
    }

    private static InvalidInputException badParam(WidgetSpec spec, ParamSpec param) {
        return invalid("TILE_PARAM_INVALID", "Invalid value of parameter '" + param.name() + "' of " + spec.type());
    }

    private static InvalidInputException invalid(String code, String message) {
        return new InvalidInputException(code, message);
    }
}
