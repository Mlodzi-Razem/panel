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

package org.mlodzirazem.panel.services.panelapi.profilecard;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.directory.sync.ProfileSyncPort;
import org.mlodzirazem.panel.services.panelapi.directory.sync.ProfileSyncPort.Mode;
import org.mlodzirazem.panel.services.panelapi.directory.sync.ProfileSyncPort.ProfileSyncException;
import org.mlodzirazem.panel.services.panelapi.directory.sync.ProfileSyncPort.RemoteProfile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Mirrors the business card of members into the directory. The Panel is the source of truth: the job title, the
 * department and the office it computes overwrite what Google holds. Nothing is written when Google already has the
 * value; in dry-run only the differences are logged, by member number and field name (never a value). Nothing throws
 * to a caller: a failure becomes a {@link Outcome} with a code.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProfileSyncService {
    public static final String FIELD_TITLE = "title";
    public static final String FIELD_DEPARTMENT = "department";
    public static final String FIELD_OFFICE = "office";
    public static final String AUDIT_OPERATION = "profilecard :: google-profile-synced";

    public enum State {
        /** The profile sync is off, or the member has nothing to mirror to. */
        SKIPPED,
        /** Google already holds the card. */
        UNCHANGED,
        /** Differences found, nothing written (dry-run). */
        DRY_RUN,
        /** Differences written. */
        SYNCED,
        FAILED
    }

    /** @param fields the names of the fields that differ (dry-run) or were written; @param code the failure code */
    public record Outcome(State state, List<String> fields, String code) {
    }

    private final ProfileCardService cards;
    private final ProfileSyncPort port;
    private final AuditLog auditLog;
    private final JdbcClient jdbc;
    private final TransactionTemplate transactions;

    public Mode mode() {
        return port.mode();
    }

    /** Synchronises one member now. */
    public Outcome sync(long memberId) {
        Mode mode = port.mode();

        if (mode == Mode.DISABLED) {
            return new Outcome(State.SKIPPED, List.of(), "");
        }

        Optional<ProfileTarget> found = cards.target(memberId);

        if (found.isEmpty()) {
            return new Outcome(State.SKIPPED, List.of(), "");
        }

        ProfileTarget target = found.get();

        try {
            return syncTarget(target, mode, new HashSet<>());
        } catch (ProfileSyncException e) {
            log.warn("Profile sync of member {} failed: {}", target.memberNumber(), e.code());
            return new Outcome(State.FAILED, List.of(), e.code());
        } catch (RuntimeException e) {
            log.warn("Profile sync of member {} failed: {}", target.memberNumber(), e.getClass().getSimpleName());
            return new Outcome(State.FAILED, List.of(), "INTERNAL_ERROR");
        }
    }

    /** The nightly full reconciliation: every member with a work address; buildings are checked once each. */
    public ReconcileReport reconcileAll() {
        Mode mode = port.mode();

        if (mode == Mode.DISABLED) {
            return new ReconcileReport(0, 0, 0, 0);
        }

        List<Long> ids = jdbc.sql("SELECT id FROM members WHERE domain_email IS NOT NULL AND btrim(domain_email) <> '' "
            + "AND status IN ('ACTIVE', 'SUSPENDED', 'PROBATION') ORDER BY id").query(Long.class).list();
        Set<String> buildingsDone = new HashSet<>();
        int changed = 0;
        int failed = 0;

        for (long id : ids) {
            Optional<ProfileTarget> found = cards.target(id);

            if (found.isEmpty()) {
                continue;
            }

            ProfileTarget target = found.get();

            try {
                Outcome outcome = syncTarget(target, mode, buildingsDone);

                if (outcome.state() == State.SYNCED || outcome.state() == State.DRY_RUN) {
                    changed++;
                }
            } catch (RuntimeException e) {
                failed++;
                log.warn("Profile sync of member {} failed: {}", target.memberNumber(),
                    e instanceof ProfileSyncException p ? p.code() : e.getClass().getSimpleName());
            }
        }

        log.info("Profile reconciliation ({}): {} members, {} differ or were written, {} failed", mode, ids.size(), changed, failed);

        return new ReconcileReport(ids.size(), changed, failed, buildingsDone.size());
    }

    public record ReconcileReport(int members, int changed, int failed, int buildingsChecked) {
    }

    private Outcome syncTarget(ProfileTarget target, Mode mode, Set<String> buildingsDone) {
        boolean apply = mode == Mode.LIVE;

        if (target.buildingId() != null && buildingsDone.add(target.buildingId())) {
            if (port.ensureBuilding(target.buildingId(), target.department(), apply)) {
                log.info("Office {} {}", target.buildingId(), apply ? "created or renamed" : "differs (dry-run)");
            }
        }

        RemoteProfile remote = port.read(target.email()).orElse(null);

        if (remote == null) {
            return new Outcome(State.FAILED, List.of(), "NOT_FOUND");
        }

        List<String> fields = new ArrayList<>();

        if (!target.title().equals(remote.title())) {
            fields.add(FIELD_TITLE);
        }

        if (!target.department().equals(remote.department())) {
            fields.add(FIELD_DEPARTMENT);
        }

        if (target.buildingId() != null && !target.buildingId().equals(remote.buildingId())) {
            fields.add(FIELD_OFFICE);
        }

        if (fields.isEmpty()) {
            return new Outcome(State.UNCHANGED, List.of(), "");
        }

        if (!apply) {
            log.info("Profile sync (dry-run), member {} differs in: {}", target.memberNumber(), String.join(", ", fields));
            return new Outcome(State.DRY_RUN, List.copyOf(fields), "");
        }

        if (port.write(target.email(), target.title(), target.department(), target.buildingId())) {
            transactions.executeWithoutResult(s -> auditLog.record(AUDIT_OPERATION,
                AuditPayload.of("memberId", target.memberId()).withFields(fields)));

            return new Outcome(State.SYNCED, List.copyOf(fields), "");
        }

        return new Outcome(State.UNCHANGED, List.of(), "");
    }
}
