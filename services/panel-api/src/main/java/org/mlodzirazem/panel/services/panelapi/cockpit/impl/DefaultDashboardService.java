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

package org.mlodzirazem.panel.services.panelapi.cockpit.impl;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.cockpit.CockpitViewer;
import org.mlodzirazem.panel.services.panelapi.cockpit.DashboardService;
import org.mlodzirazem.panel.services.panelapi.cockpit.DashboardView;
import org.mlodzirazem.panel.services.panelapi.cockpit.Tile;
import org.mlodzirazem.panel.services.panelapi.cockpit.WidgetCatalog;
import org.mlodzirazem.panel.services.panelapi.cockpit.WidgetSpec;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.core.error.InvalidInputException;
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
class DefaultDashboardService implements DashboardService {
    static final int MAX_PRIVATE_DASHBOARDS = 30;
    private static final int MAX_NAME_LENGTH = 80;

    private static final String COLUMNS = "id, name, owner_id, shared, is_default, layout::text AS layout, "
        + "COALESCE(updated_at, created_at) AS changed_at";

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final AuditLog auditLog;

    private record Row(long id, String name, @Nullable Long ownerId, boolean shared, boolean isDefault, String layout,
                       Instant changedAt) {
    }

    /** A dashboard with its tiles read from the stored layout. */
    private record Entry(Row row, List<Tile> tiles) {
    }

    @Override
    @Transactional(readOnly = true)
    public List<DashboardView> list(CockpitViewer viewer) {
        return listed(viewer);
    }

    @Override
    @Transactional(readOnly = true)
    public DashboardView get(CockpitViewer viewer, long id) {
        return detail(viewer, id);
    }

    @Override
    @Transactional
    public DashboardView create(CockpitViewer viewer, String name, boolean shared, List<Tile> layout) {
        String clean = cleanName(name);

        if (shared && !viewer.manager()) {
            throw new ForbiddenException("FEES_MANAGE is required to create a shared dashboard");
        }

        List<Tile> tiles = WidgetCatalog.validateLayout(layout, viewer.scope());

        return insert(viewer, clean, shared, tiles, "finance :: dashboard-create");
    }

    @Override
    @Transactional
    public DashboardView update(CockpitViewer viewer, long id, @Nullable String name, @Nullable List<Tile> layout) {
        Entry entry = visible(viewer, id);
        Row row = entry.row();
        requireEditable(row, viewer);
        String clean = name == null ? row.name() : cleanName(name);
        List<Tile> tiles = layout == null ? entry.tiles() : WidgetCatalog.validateLayout(layout, viewer.scope());

        if (!clean.equalsIgnoreCase(row.name())) {
            requireFreeName(clean, row.shared(), row.ownerId(), id);
        }

        jdbc.sql("UPDATE finance_dashboards SET name = :name, layout = CAST(:layout AS jsonb), "
                + "updated_at = CURRENT_TIMESTAMP, updated_by_user_id = :me WHERE id = :id")
            .param("name", clean).param("layout", write(tiles)).param("me", viewer.memberId()).param("id", id)
            .update();

        List<String> fields = new ArrayList<>();

        if (name != null) {
            fields.add("name");
        }

        if (layout != null) {
            fields.add("layout");
        }

        auditLog.record("finance :: dashboard-update", AuditPayload.of("dashboardId", id).withFields(fields));

        return detail(viewer, id);
    }

    @Override
    @Transactional
    public void delete(CockpitViewer viewer, long id) {
        Row row = visible(viewer, id).row();
        requireEditable(row, viewer);

        if (row.isDefault()) {
            throw new RuleViolationException("DASHBOARD_DEFAULT_PROTECTED", "The default dashboard cannot be deleted");
        }

        jdbc.sql("DELETE FROM finance_dashboards WHERE id = :id").param("id", id).update();
        auditLog.record("finance :: dashboard-delete", AuditPayload.of("dashboardId", id));
    }

    @Override
    @Transactional
    public DashboardView duplicate(CockpitViewer viewer, long id, String name, boolean shared) {
        Entry source = visible(viewer, id);
        String clean = cleanName(name);

        if (shared && !viewer.manager()) {
            throw new ForbiddenException("FEES_MANAGE is required to create a shared dashboard");
        }

        return insert(viewer, clean, shared, WidgetCatalog.validateLayout(source.tiles(), viewer.scope()),
            "finance :: dashboard-duplicate");
    }

    private DashboardView insert(CockpitViewer viewer, String name, boolean shared, List<Tile> tiles,
                                 String operation) {
        requireFreeName(name, shared, viewer.memberId(), null);

        if (!shared) {
            int owned = jdbc.sql("SELECT COUNT(*) FROM finance_dashboards WHERE owner_id = :me AND NOT shared")
                            .param("me", viewer.memberId()).query(Integer.class).single();

            if (owned >= MAX_PRIVATE_DASHBOARDS) {
                throw new RuleViolationException("DASHBOARD_LIMIT",
                    "At most " + MAX_PRIVATE_DASHBOARDS + " private dashboards are allowed");
            }
        }

        long id = jdbc.sql("INSERT INTO finance_dashboards (name, owner_id, shared, layout, created_by_user_id) "
                + "VALUES (:name, :me, :shared, CAST(:layout AS jsonb), :me) RETURNING id")
                      .param("name", name).param("me", viewer.memberId()).param("shared", shared)
                      .param("layout", write(tiles))
                      .query(Long.class).single();

        auditLog.record(operation, AuditPayload.of("dashboardId", id).withFields(List.of("name", "layout", "shared")));

        return detail(viewer, id);
    }

    /**
     * The list the viewer sees, layouts left out. A district reader does not see a shared dashboard they cannot draw
     * in full, and their default is the first shared dashboard that they can (the stored default is for global
     * readers only).
     */
    private List<DashboardView> listed(CockpitViewer viewer) {
        List<DashboardView> result = new ArrayList<>();
        boolean localDefault = false;

        for (Entry entry : entries(viewer)) {
            if (!visibleTo(entry, viewer)) {
                continue;
            }

            boolean isDefault;

            if (viewer.scope().global()) {
                isDefault = entry.row().isDefault();
            } else {
                isDefault = !localDefault && entry.row().shared();
                localDefault |= isDefault;
            }

            result.add(view(entry.row(), viewer, isDefault, List.of()));
        }

        return result;
    }

    private List<Entry> entries(CockpitViewer viewer) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM finance_dashboards WHERE shared OR owner_id = :me "
                + "ORDER BY is_default DESC, shared DESC, LOWER(name), id")
                   .param("me", viewer.memberId())
                   .query((rs, n) -> row(rs))
                   .list().stream().map(this::entry).toList();
    }

    /** A dashboard the viewer may open; anything else is reported as missing. */
    private Entry visible(CockpitViewer viewer, long id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM finance_dashboards WHERE id = :id AND (shared OR owner_id = :me)")
                   .param("id", id).param("me", viewer.memberId())
                   .query((rs, n) -> row(rs)).optional()
                   .map(this::entry)
                   .filter(e -> visibleTo(e, viewer))
                   .orElseThrow(() -> new NotFoundException("Dashboard", id));
    }

    private DashboardView detail(CockpitViewer viewer, long id) {
        Entry entry = visible(viewer, id);

        return view(entry.row(), viewer, defaultDashboard(viewer, entry), entry.tiles());
    }

    private boolean defaultDashboard(CockpitViewer viewer, Entry entry) {
        if (viewer.scope().global()) {
            return entry.row().isDefault();
        }

        return listed(viewer).stream().anyMatch(d -> d.id() == entry.row().id() && d.defaultDashboard());
    }

    /** Global readers see everything; a district reader does not see shared dashboards they cannot draw in full. */
    private static boolean visibleTo(Entry entry, CockpitViewer viewer) {
        return viewer.scope().global() || !entry.row().shared() || drawable(entry.tiles(), viewer);
    }

    private static boolean drawable(List<Tile> tiles, CockpitViewer viewer) {
        return tiles.stream().allMatch(t -> {
            WidgetSpec spec = WidgetCatalog.find(t.widget());

            return spec != null && viewer.scope().covers(spec, t.params());
        });
    }

    private static void requireEditable(Row row, CockpitViewer viewer) {
        if (!editable(row, viewer)) {
            throw new ForbiddenException(row.shared()
                ? "FEES_MANAGE is required to change a shared dashboard" : "Only the owner may change this dashboard");
        }
    }

    private static boolean editable(Row row, CockpitViewer viewer) {
        return row.shared() ? viewer.manager() : row.ownerId() != null && row.ownerId() == viewer.memberId();
    }

    private void requireFreeName(String name, boolean shared, @Nullable Long owner, @Nullable Long exceptId) {
        boolean taken = jdbc.sql("""
            SELECT EXISTS (
                SELECT 1 FROM finance_dashboards
                WHERE LOWER(name) = LOWER(:name) AND shared = :shared AND id <> :except
                  AND (shared OR owner_id = :owner))
            """)
                            .param("name", name).param("shared", shared).param("owner", owner)
                            .param("except", exceptId == null ? -1L : exceptId)
                            .query(Boolean.class).single();

        if (taken) {
            throw new ConflictException("DASHBOARD_NAME_TAKEN", "A dashboard with this name exists", List.of("name"));
        }
    }

    private static String cleanName(@Nullable String name) {
        String clean = name == null ? "" : name.strip();

        if (clean.isEmpty() || clean.length() > MAX_NAME_LENGTH) {
            throw new InvalidInputException("DASHBOARD_NAME_INVALID",
                "A dashboard name has 1-" + MAX_NAME_LENGTH + " characters");
        }

        return clean;
    }

    private static Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Row(rs.getLong("id"), rs.getString("name"), rs.getObject("owner_id", Long.class),
            rs.getBoolean("shared"), rs.getBoolean("is_default"), rs.getString("layout"),
            rs.getTimestamp("changed_at").toInstant());
    }

    private Entry entry(Row row) {
        return new Entry(row, read(row.layout()));
    }

    private static DashboardView view(Row row, CockpitViewer viewer, boolean defaultDashboard, List<Tile> layout) {
        return new DashboardView(row.id(), row.name(), row.shared(), defaultDashboard,
            row.ownerId() != null && row.ownerId() == viewer.memberId(), editable(row, viewer), row.changedAt(),
            layout);
    }

    private List<Tile> read(String layout) {
        return json.readValue(layout, new TypeReference<List<Tile>>() {
        });
    }

    private String write(List<Tile> tiles) {
        return json.writeValueAsString(tiles);
    }
}
