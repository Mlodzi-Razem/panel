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

package org.mlodzirazem.panel.services.panelapi.bodysync;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.directory.sync.GroupSyncPort;
import org.mlodzirazem.panel.services.panelapi.directory.sync.GroupSyncPort.GroupChange;
import org.mlodzirazem.panel.services.panelapi.directory.sync.GroupSyncPort.GroupSyncException;
import org.mlodzirazem.panel.services.panelapi.directory.sync.GroupSyncPort.Mode;
import org.mlodzirazem.panel.services.panelapi.directory.sync.GroupSyncPort.Outcome;
import org.mlodzirazem.panel.services.panelapi.directory.sync.GroupSyncPort.Plan;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Keeps the Google groups of an organ in step with its mandates. The register stays the source of truth; this class
 * only projects it, records the outcome in {@code body_sync_status} (one overwritten row per organ) and retries with a
 * growing delay. Nothing here throws to a caller: a failure becomes a status. Everything sits behind the existing
 * flags of the directory: with them off the outcome is DISABLED and the report shows only what would be kept.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BodySyncService {
    static final int MAX_ATTEMPTS = 5;
    private static final Duration BASE_DELAY = Duration.ofMinutes(1);
    private static final Duration MAX_DELAY = Duration.ofHours(1);

    private final JdbcClient jdbc;
    private final GroupSyncPort port;
    private final BodyLinkedResources resources;
    private final SpaceManagerPort spaces;
    private final Clock clock;

    public Mode mode() {
        return port.mode();
    }

    public SyncStatus status(long bodyId) {
        Optional<SyncStatus> row = jdbc.sql("SELECT state, error_code, attempts, pending_since, last_attempt_at, last_success_at, "
                + "next_attempt_at, planned_changes, applied_changes FROM body_sync_status WHERE body_id = :id")
            .param("id", bodyId)
            .query((rs, i) -> new SyncStatus(rs.getString("state"), rs.getString("error_code"), rs.getInt("attempts"),
                instant(rs.getTimestamp("pending_since")), instant(rs.getTimestamp("last_attempt_at")),
                instant(rs.getTimestamp("last_success_at")), instant(rs.getTimestamp("next_attempt_at")),
                (Integer) rs.getObject("planned_changes"), (Integer) rs.getObject("applied_changes")))
            .optional();

        return row.orElseGet(() -> new SyncStatus(resources.groupAddresses(bodyId).isEmpty() ? "NO_GROUPS"
            : port.mode() == Mode.DISABLED ? "DISABLED" : "PENDING", null, 0, null, null, null, null, null, null));
    }

    /** Marks the organ as waiting for a synchronisation (the mandates changed). */
    public void markPending(long bodyId) {
        jdbc.sql("INSERT INTO body_sync_status (body_id, state, pending_since) VALUES (:id, 'PENDING', :now) "
                + "ON CONFLICT (body_id) DO UPDATE SET state = 'PENDING', "
                + "pending_since = COALESCE(body_sync_status.pending_since, EXCLUDED.pending_since)")
            .param("id", bodyId).param("now", Timestamp.from(clock.instant())).update();
    }

    /** Synchronises the organ now and records the outcome. */
    public SyncStatus sync(long bodyId) {
        Instant now = clock.instant();
        List<String> groups = resources.groupAddresses(bodyId);

        if (groups.isEmpty()) {
            write(bodyId, "NO_GROUPS", null, 0, null, now, null, null, null);

            return status(bodyId);
        }

        int attempts = status(bodyId).attempts();

        try {
            Mode mode = port.mode();

            if (mode == Mode.LIVE) {
                Outcome outcome = port.apply(groups);

                if (outcome.refusal() != null) {
                    fail(bodyId, outcome.refusal(), attempts, now, outcome.plan().plannedChanges());
                } else if (outcome.plan().missingGroups() > 0) {
                    fail(bodyId, "GROUP_MISSING", attempts, now, outcome.plan().plannedChanges());
                } else {
                    write(bodyId, "OK", null, 0, now, now, null, outcome.plan().plannedChanges(), outcome.applied());
                    reconcileSpaceManagers(bodyId);
                }
            } else {
                Plan plan = port.plan(groups);
                boolean disabled = mode == Mode.DISABLED;

                write(bodyId, disabled ? "DISABLED" : "DRY_RUN", null, 0, null, now, null,
                    disabled ? null : plan.plannedChanges(), null);
            }
        } catch (GroupSyncException e) {
            fail(bodyId, e.code(), attempts, now, null);
        } catch (RuntimeException e) {
            log.warn("Organ {} synchronisation failed: {}", bodyId, e.getClass().getSimpleName());
            fail(bodyId, "INTERNAL_ERROR", attempts, now, null);
        }

        return status(bodyId);
    }

    /** The differences for the organ, computed now (this contacts Google when the directory is enabled). */
    public SyncReport report(long bodyId) {
        List<String> groups = resources.groupAddresses(bodyId);
        Plan plan = groups.isEmpty() ? new Plan(port.mode(), List.of()) : port.plan(groups);
        Set<String> addresses = new java.util.TreeSet<>();
        plan.groups().forEach(g -> addresses.addAll(g.toAdd()));
        Map<String, String> names = namesOf(addresses);

        boolean compared = plan.groups().stream().anyMatch(GroupChange::compared);
        List<SyncReport.GroupLine> lines = plan.groups().stream().map(g -> new SyncReport.GroupLine(g.group(), g.missing(),
            g.desiredCount(), g.toAdd().stream().map(a -> names.getOrDefault(a, a)).sorted().toList(), g.toRemove())).toList();

        return new SyncReport(plan.mode(), compared, lines);
    }

    /** The nightly full reconciliation: every organ that owns a group. */
    public void reconcileAll() {
        List<Long> ids = jdbc.sql("SELECT DISTINCT body_id FROM (SELECT id AS body_id FROM bodies "
                + "WHERE email IS NOT NULL AND btrim(email) <> '' UNION SELECT body_id FROM body_linked_resources "
                + "WHERE kind <> 'DRIVE_FOLDER') x ORDER BY body_id").query(Long.class).list();

        for (long id : ids) {
            sync(id);
        }
    }

    /** Retries what failed and is due, and what stayed pending for long. */
    public void retryDue() {
        List<Long> due = jdbc.sql("SELECT body_id FROM body_sync_status WHERE next_attempt_at IS NOT NULL AND next_attempt_at <= :now")
            .param("now", Timestamp.from(clock.instant())).query(Long.class).list();

        for (long id : due) {
            sync(id);
        }
    }

    private void reconcileSpaceManagers(long bodyId) {
        try {
            if (spaces.enabled()) {
                spaces.reconcile(bodyId);
            }
        } catch (RuntimeException e) {
            log.warn("Organ {} space managers failed: {}", bodyId, e.getClass().getSimpleName());
        }
    }

    private void fail(long bodyId, String code, int previousAttempts, Instant now, @Nullable Integer planned) {
        int attempts = previousAttempts + 1;
        Instant next = attempts >= MAX_ATTEMPTS ? null : now.plus(delay(attempts));

        write(bodyId, "ERROR", code, attempts, null, now, next, planned, null);
    }

    static Duration delay(int attempts) {
        Duration d = BASE_DELAY.multipliedBy(1L << Math.min(attempts - 1, 10));

        return d.compareTo(MAX_DELAY) > 0 ? MAX_DELAY : d;
    }

    private void write(long bodyId, String state, @Nullable String code, int attempts, @Nullable Instant success,
                       Instant attemptAt, @Nullable Instant next, @Nullable Integer planned,
                       @Nullable Integer applied) {
        jdbc.sql("INSERT INTO body_sync_status (body_id, state, error_code, attempts, last_attempt_at, last_success_at, "
                + "next_attempt_at, planned_changes, applied_changes) VALUES (:id, :state, :code, :attempts, :attempt, :success, "
                + ":next, :planned, :applied) ON CONFLICT (body_id) DO UPDATE SET state = EXCLUDED.state, "
                + "error_code = EXCLUDED.error_code, attempts = EXCLUDED.attempts, last_attempt_at = EXCLUDED.last_attempt_at, "
                + "last_success_at = COALESCE(EXCLUDED.last_success_at, body_sync_status.last_success_at), "
                + "next_attempt_at = EXCLUDED.next_attempt_at, planned_changes = EXCLUDED.planned_changes, "
                + "applied_changes = EXCLUDED.applied_changes, "
                + "pending_since = CASE WHEN EXCLUDED.state = 'ERROR' THEN body_sync_status.pending_since ELSE NULL END")
            .param("id", bodyId).param("state", state).param("code", code).param("attempts", attempts)
            .param("attempt", Timestamp.from(attemptAt)).param("success", success == null ? null : Timestamp.from(success))
            .param("next", next == null ? null : Timestamp.from(next)).param("planned", planned).param("applied", applied)
            .update();
    }

    private Map<String, String> namesOf(Set<String> addresses) {
        Map<String, String> names = new HashMap<>();

        if (addresses.isEmpty()) {
            return names;
        }

        jdbc.sql("SELECT lower(domain_email) AS email, preferred_name_first || ' ' || preferred_name_last AS name "
                + "FROM members WHERE lower(domain_email) IN (:emails)")
            .param("emails", addresses.stream().map(a -> a.toLowerCase(Locale.ROOT)).toList())
            .query((rs, i) -> Map.entry(rs.getString("email"), rs.getString("name")))
            .list().forEach(e -> names.put(e.getKey(), e.getValue()));

        return names;
    }

    private static @Nullable Instant instant(@Nullable Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
