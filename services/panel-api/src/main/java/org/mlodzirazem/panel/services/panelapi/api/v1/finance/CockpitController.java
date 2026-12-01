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

package org.mlodzirazem.panel.services.panelapi.api.v1.finance;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.ApiException;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.Caller;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.CallerResolver;
import org.mlodzirazem.panel.services.panelapi.cockpit.CockpitData;
import org.mlodzirazem.panel.services.panelapi.cockpit.CockpitDataService;
import org.mlodzirazem.panel.services.panelapi.cockpit.CockpitScope;
import org.mlodzirazem.panel.services.panelapi.cockpit.CockpitViewer;
import org.mlodzirazem.panel.services.panelapi.cockpit.DashboardService;
import org.mlodzirazem.panel.services.panelapi.cockpit.DashboardView;
import org.mlodzirazem.panel.services.panelapi.cockpit.Tile;
import org.mlodzirazem.panel.services.panelapi.cockpit.WidgetCatalog;
import org.mlodzirazem.panel.services.panelapi.cockpit.WidgetSpec;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The treasurer's finance cockpit: widget data and dashboards. Everything needs FEES_READ; the ledger widgets need it
 * globally, the fee widgets are limited to the districts of the reader. A district reader is served only the widgets
 * and dashboards they can draw in full. Shared dashboards are edited by global FEES_MANAGE.
 */
@RestController
@RequestMapping("/finance/cockpit")
@RequiredArgsConstructor
public class CockpitController {
    private final CallerResolver callers;
    private final CockpitDataService data;
    private final DashboardService dashboards;

    public record TileRequest(
        @Nullable String id,
        @Nullable String widget,
        @Nullable String title,
        @Nullable Map<String, Object> params,
        @Nullable Integer x,
        @Nullable Integer y,
        @Nullable Integer w,
        @Nullable Integer h
    ) {
    }

    public record CreateRequest(@Nullable String name, @Nullable Boolean shared, @Nullable List<TileRequest> layout) {
    }

    public record UpdateRequest(@Nullable String name, @Nullable List<TileRequest> layout) {
    }

    public record DuplicateRequest(@Nullable String name, @Nullable Boolean shared) {
    }

    public record Catalog(List<WidgetSpec> widgets, List<String> ranges, List<String> granularities, int gridColumns,
                          int maxTiles, int maxTileHeight, int maxTitleLength,
                          List<CockpitData.Category> categories) {
    }

    /**
     * The widgets the reader may draw. Without global FEES_READ there are no ledger widgets, the stat widget offers
     * only the fee metrics and no ledger categories are listed.
     */
    @GetMapping("/catalog")
    public Catalog catalog() {
        CockpitScope scope = scope(reader());

        return new Catalog(WidgetCatalog.widgetsFor(scope), WidgetCatalog.RANGES, WidgetCatalog.GRANULARITIES,
            WidgetCatalog.GRID_COLUMNS, WidgetCatalog.MAX_TILES, WidgetCatalog.MAX_TILE_HEIGHT,
            WidgetCatalog.MAX_TITLE_LENGTH, scope.global() ? data.categories() : List.of());
    }

    /**
     * Data of one widget. The parameters are those of the widget in the catalog; {@code from} and {@code to}
     * (ISO dates) replace its {@code range}.
     */
    @GetMapping("/data/{widget}")
    public Object data(@PathVariable("widget") String widget, @RequestParam Map<String, String> query) {
        Caller caller = reader();
        Map<String, String> params = new LinkedHashMap<>(query);
        LocalDate from = date("from", params.remove("from"));
        LocalDate to = date("to", params.remove("to"));

        return data.data(widget, params, from, to, scope(caller));
    }

    @GetMapping("/dashboards")
    public List<DashboardView> list() {
        return dashboards.list(viewer(reader()));
    }

    @GetMapping("/dashboards/{id}")
    public DashboardView get(@PathVariable("id") long id) {
        return dashboards.get(viewer(reader()), id);
    }

    @PostMapping("/dashboards")
    @ResponseStatus(HttpStatus.CREATED)
    public DashboardView create(@RequestBody CreateRequest request) {
        return dashboards.create(viewer(reader()), request.name() == null ? "" : request.name(),
            Boolean.TRUE.equals(request.shared()), tiles(request.layout() == null ? List.of() : request.layout()));
    }

    @PatchMapping("/dashboards/{id}")
    public DashboardView update(@PathVariable("id") long id, @RequestBody UpdateRequest request) {
        return dashboards.update(viewer(reader()), id, request.name(),
            request.layout() == null ? null : tiles(request.layout()));
    }

    @DeleteMapping("/dashboards/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("id") long id) {
        dashboards.delete(viewer(reader()), id);
    }

    @PostMapping("/dashboards/{id}/duplicate")
    @ResponseStatus(HttpStatus.CREATED)
    public DashboardView duplicate(@PathVariable("id") long id, @RequestBody DuplicateRequest request) {
        return dashboards.duplicate(viewer(reader()), id, request.name() == null ? "" : request.name(),
            Boolean.TRUE.equals(request.shared()));
    }

    private Caller reader() {
        Caller caller = callers.require();

        if (!caller.permissions().can(PermissionType.FEES_READ)) {
            throw new ForbiddenException("FEES_READ is required");
        }

        return caller;
    }

    private static CockpitScope scope(Caller caller) {
        var permissions = caller.permissions();

        return new CockpitScope(permissions.canGlobally(PermissionType.FEES_READ),
            permissions.districtsWith(PermissionType.FEES_READ));
    }

    private static CockpitViewer viewer(Caller caller) {
        return new CockpitViewer(caller.id(), caller.permissions().canGlobally(PermissionType.FEES_MANAGE),
            scope(caller));
    }

    private static @Nullable LocalDate date(String field, @Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }

        try {
            return LocalDate.parse(raw.strip());
        } catch (DateTimeParseException e) {
            throw ApiException.badRequest("INVALID_" + field.toUpperCase(), "Invalid date in '" + field + "'",
                List.of(field));
        }
    }

    private static List<Tile> tiles(List<TileRequest> layout) {
        List<Tile> result = new ArrayList<>();

        for (TileRequest t : layout) {
            if (t.id() == null || t.widget() == null || t.x() == null || t.y() == null || t.w() == null
                || t.h() == null) {
                throw ApiException.badRequest("TILE_INVALID", "A tile needs id, widget, x, y, w and h", List.of());
            }

            result.add(new Tile(t.id(), t.widget(), t.title(), params(t), t.x(), t.y(), t.w(), t.h()));
        }

        return result;
    }

    private static Map<String, String> params(TileRequest tile) {
        Map<String, String> result = new LinkedHashMap<>();

        if (tile.params() == null) {
            return result;
        }

        for (var entry : tile.params().entrySet()) {
            Object value = entry.getValue();

            if (value == null) {
                continue;
            }

            if (value instanceof String || value instanceof Number || value instanceof Boolean) {
                result.put(entry.getKey(), value.toString());
            } else if (value instanceof List<?> list && list.stream().allMatch(v -> v instanceof Number
                || v instanceof String)) {
                result.put(entry.getKey(), String.join(",", list.stream().map(Object::toString).toList()));
            } else {
                throw ApiException.badRequest("TILE_PARAM_INVALID",
                    "Invalid value of parameter '" + entry.getKey() + "'", List.of());
            }
        }

        return result;
    }
}
