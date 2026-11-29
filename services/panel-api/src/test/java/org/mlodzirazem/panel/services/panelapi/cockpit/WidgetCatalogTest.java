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

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.core.error.DomainException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WidgetCatalogTest {
    private static Tile tile(String id, String widget, Map<String, String> params, int x, int y, int w, int h) {
        return new Tile(id, widget, null, params, x, y, w, h);
    }

    private static Tile stat(String id, int x, int y) {
        return tile(id, "stat", Map.of("metric", "BALANCE"), x, y, 3, 2);
    }

    private static String codeOf(List<Tile> layout) {
        try {
            WidgetCatalog.validateLayout(layout);
        } catch (DomainException e) {
            return e.getCode();
        }

        return "NONE";
    }

    @Test
    void validLayoutPassesAndParametersAreCanonical() {
        var tiles = WidgetCatalog.validateLayout(List.of(
            tile("a", "byCategory", Map.of("categoryIds", " 7, 3,7 ", "limit", "5"), 0, 0, 6, 4),
            new Tile("b", "stat", "  Saldo  ", Map.of("metric", "BALANCE"), 6, 0, 3, 2)));

        assertThat(tiles.get(0).params()).containsEntry("categoryIds", "3,7").containsEntry("limit", "5");
        assertThat(tiles.get(1).title()).isEqualTo("Saldo");
    }

    @Test
    void everyWidgetOfTheCatalogHasADefaultSizeInsideTheGrid() {
        for (WidgetSpec spec : WidgetCatalog.widgets()) {
            assertThat(spec.defaultWidth()).isBetween(1, WidgetCatalog.GRID_COLUMNS);
            assertThat(spec.defaultHeight()).isBetween(1, WidgetCatalog.MAX_TILE_HEIGHT);
        }

        assertThat(WidgetCatalog.widgets()).extracting(WidgetSpec::type).containsExactly("stat", "timeseries",
            "byCategory", "table", "collection", "arrearsByDistrict", "documentsMissing");
    }

    @Test
    void unknownWidgetAndParametersAreRefused() {
        assertThat(codeOf(List.of(tile("a", "gauge", Map.of(), 0, 0, 3, 2)))).isEqualTo("TILE_WIDGET_UNKNOWN");
        assertThat(codeOf(List.of(tile("a", "stat", Map.of("metric", "BALANCE", "colour", "red"), 0, 0, 3, 2))))
            .isEqualTo("TILE_PARAM_UNKNOWN");
        assertThat(codeOf(List.of(tile("a", "stat", Map.of(), 0, 0, 3, 2)))).isEqualTo("TILE_PARAM_REQUIRED");
        assertThat(codeOf(List.of(tile("a", "stat", Map.of("metric", "PROFIT"), 0, 0, 3, 2))))
            .isEqualTo("TILE_PARAM_INVALID");
        assertThat(codeOf(List.of(tile("a", "byCategory", Map.of("limit", "99"), 0, 0, 6, 4))))
            .isEqualTo("TILE_PARAM_INVALID");
        assertThat(codeOf(List.of(tile("a", "byCategory", Map.of("categoryIds", "1,x"), 0, 0, 6, 4))))
            .isEqualTo("TILE_PARAM_INVALID");
        assertThat(codeOf(List.of(tile("a", "collection", Map.of("districtId", "0"), 0, 0, 6, 4))))
            .isEqualTo("TILE_PARAM_INVALID");
    }

    @Test
    void geometryAndIdsAreChecked() {
        assertThat(codeOf(List.of(tile("a", "stat", Map.of("metric", "BALANCE"), 10, 0, 3, 2))))
            .isEqualTo("TILE_GEOMETRY_INVALID");
        assertThat(codeOf(List.of(tile("a", "stat", Map.of("metric", "BALANCE"), 0, -1, 3, 2))))
            .isEqualTo("TILE_GEOMETRY_INVALID");
        assertThat(codeOf(List.of(tile("a", "stat", Map.of("metric", "BALANCE"), 0, 0, 3, 0))))
            .isEqualTo("TILE_GEOMETRY_INVALID");
        assertThat(codeOf(List.of(stat("a", 0, 0), stat("a", 3, 0)))).isEqualTo("TILE_ID_DUPLICATE");
        assertThat(codeOf(List.of(stat("a b", 0, 0)))).isEqualTo("TILE_ID_INVALID");
        assertThat(codeOf(List.of(stat("a", 0, 0), stat("b", 2, 1)))).isEqualTo("TILE_OVERLAP");
        assertThat(WidgetCatalog.validateLayout(List.of(stat("a", 0, 0), stat("b", 3, 0), stat("c", 0, 2)))).hasSize(3);
    }

    @Test
    void sizeAndTitleLimitsApply() {
        List<Tile> many = new ArrayList<>();

        for (int i = 0; i <= WidgetCatalog.MAX_TILES; i++) {
            many.add(stat("t" + i, (i % 4) * 3, (i / 4) * 2));
        }

        assertThat(codeOf(many)).isEqualTo("LAYOUT_TOO_MANY_TILES");
        assertThat(codeOf(List.of(new Tile("a", "stat", "x".repeat(81), Map.of("metric", "BALANCE"), 0, 0, 3, 2))))
            .isEqualTo("TILE_TITLE_TOO_LONG");
    }

    @Test
    void resolvedParametersCarryDefaults() {
        Map<String, String> resolved = WidgetCatalog.resolveParams(WidgetCatalog.require("timeseries"),
            Map.of("series", "NET"));

        assertThat(resolved).containsEntry("style", "LINE").containsEntry("granularity", "MONTH")
                            .containsEntry("range", "LAST_12_MONTHS").doesNotContainKey("categoryIds");
    }
}
