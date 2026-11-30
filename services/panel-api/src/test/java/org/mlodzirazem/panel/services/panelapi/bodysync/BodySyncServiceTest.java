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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.directory.sync.GroupSyncPort;
import org.mlodzirazem.panel.services.panelapi.directory.sync.GroupSyncPort.GroupChange;
import org.mlodzirazem.panel.services.panelapi.directory.sync.GroupSyncPort.GroupSyncException;
import org.mlodzirazem.panel.services.panelapi.directory.sync.GroupSyncPort.Mode;
import org.mlodzirazem.panel.services.panelapi.directory.sync.GroupSyncPort.Outcome;
import org.mlodzirazem.panel.services.panelapi.directory.sync.GroupSyncPort.Plan;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@PostgresTest
class BodySyncServiceTest extends DomainTestSupport {
    private static final Instant T0 = Instant.parse("2026-11-30T10:00:00Z");

    @Autowired
    JdbcClient client;

    @Autowired
    BodyLinkedResources resources;

    FakePort port;
    long bodyId;

    static final class FakePort implements GroupSyncPort {
        Mode mode = Mode.LIVE;
        RuntimeException failure;
        String refusal;
        boolean missing;
        int applyCalls;
        List<String> lastGroups = List.of();

        @Override
        public Mode mode() {
            return mode;
        }

        @Override
        public Plan plan(Collection<String> groups) {
            lastGroups = List.copyOf(groups);

            return new Plan(mode, groups.stream().map(g -> new GroupChange(g, missing, mode != Mode.DISABLED, 2,
                List.of("new.person@example.org"), List.of())).toList());
        }

        @Override
        public Outcome apply(Collection<String> groups) {
            applyCalls++;

            if (failure != null) {
                throw failure;
            }

            Plan plan = plan(groups);

            return new Outcome(plan, refusal == null ? plan.plannedChanges() : 0, refusal);
        }
    }

    @BeforeEach
    void body() {
        port = new FakePort();
        bodyId = board("mazowieckie").getId();
        jdbc.update("UPDATE bodies SET email = 'zo.mazowieckie@mlodzirazem.org' WHERE id = ?", bodyId);
    }

    private BodySyncService service(Instant now) {
        return new BodySyncService(client, port, resources, new DisabledSpaces(), Clock.fixed(now, ZoneOffset.UTC));
    }

    private static final class DisabledSpaces implements SpaceManagerPort {
        @Override
        public boolean enabled() {
            return false;
        }

        @Override
        public void reconcile(long bodyId) {
        }
    }

    @Test
    void aLiveSyncRecordsOkWithTheAppliedChanges() {
        SyncStatus status = service(T0).sync(bodyId);

        assertThat(status.state()).isEqualTo("OK");
        assertThat(status.appliedChanges()).isEqualTo(1);
        assertThat(status.attempts()).isZero();
        assertThat(status.lastSuccessAt()).isEqualTo(T0);
        assertThat(port.lastGroups).containsExactly("zo.mazowieckie@mlodzirazem.org");
    }

    @Test
    void linkedGroupsAndMailboxesAreSyncedWithTheMainGroupButFoldersAreNot() {
        TMember admin = newMember("Ada", "Admin", "mazowieckie");
        resources.add(admin.getId(), bodyId, "SHARED_MAILBOX", "Biuro.Mazowieckie@mlodzirazem.org", "Skrzynka biura");
        resources.add(admin.getId(), bodyId, "GOOGLE_GROUP", "zo.mazowieckie.lista@mlodzirazem.org", null);
        resources.add(admin.getId(), bodyId, "DRIVE_FOLDER", "https://drive.google.com/drive/folders/abc", "Dysk");

        service(T0).sync(bodyId);

        assertThat(port.lastGroups.getFirst()).isEqualTo("zo.mazowieckie@mlodzirazem.org");
        assertThat(port.lastGroups).containsExactlyInAnyOrder("zo.mazowieckie@mlodzirazem.org",
            "biuro.mazowieckie@mlodzirazem.org", "zo.mazowieckie.lista@mlodzirazem.org");
    }

    @Test
    void aFailureIsRecordedWithACodeAndRetriedWithAGrowingDelayUntilTheLimit() {
        port.failure = new GroupSyncException("TOKEN_FAILED");

        SyncStatus first = service(T0).sync(bodyId);

        assertThat(first.state()).isEqualTo("ERROR");
        assertThat(first.errorCode()).isEqualTo("TOKEN_FAILED");
        assertThat(first.attempts()).isEqualTo(1);
        assertThat(first.nextAttemptAt()).isEqualTo(T0.plus(Duration.ofMinutes(1)));

        // not yet due
        service(T0.plusSeconds(30)).retryDue();
        assertThat(port.applyCalls).isEqualTo(1);

        // due: second attempt fails, the delay doubles
        service(T0.plus(Duration.ofMinutes(2))).retryDue();
        SyncStatus second = service(T0).status(bodyId);
        assertThat(port.applyCalls).isEqualTo(2);
        assertThat(second.attempts()).isEqualTo(2);
        assertThat(second.nextAttemptAt()).isEqualTo(T0.plus(Duration.ofMinutes(2)).plus(Duration.ofMinutes(2)));

        Instant now = T0.plus(Duration.ofHours(1));
        for (int i = 0; i < BodySyncService.MAX_ATTEMPTS; i++) {
            service(now).sync(bodyId);
        }

        assertThat(service(now).status(bodyId).nextAttemptAt()).isNull();
        assertThat(service(now).status(bodyId).state()).isEqualTo("ERROR");
    }

    @Test
    void aSuccessfulRetryClearsTheError() {
        port.failure = new GroupSyncException("RATE_LIMITED");
        service(T0).sync(bodyId);

        port.failure = null;
        service(T0.plus(Duration.ofMinutes(5))).retryDue();

        SyncStatus status = service(T0).status(bodyId);
        assertThat(status.state()).isEqualTo("OK");
        assertThat(status.errorCode()).isNull();
        assertThat(status.attempts()).isZero();
        assertThat(status.nextAttemptAt()).isNull();
    }

    @Test
    void aRefusedPlanAndAMissingGroupAreErrorsWithTheirOwnCodes() {
        port.refusal = "TOO_MANY_CHANGES";
        assertThat(service(T0).sync(bodyId).errorCode()).isEqualTo("TOO_MANY_CHANGES");

        port.refusal = null;
        port.missing = true;
        assertThat(service(T0).sync(bodyId).errorCode()).isEqualTo("GROUP_MISSING");
    }

    @Test
    void withTheFlagsOffTheStateIsDisabledAndNothingIsApplied() {
        port.mode = Mode.DISABLED;

        SyncStatus status = service(T0).sync(bodyId);

        assertThat(status.state()).isEqualTo("DISABLED");
        assertThat(port.applyCalls).isZero();
        assertThat(service(T0).status(board("slaskie").getId()).state()).isEqualTo("NO_GROUPS");
    }

    @Test
    void aDryRunRecordsHowManyChangesItWouldMake() {
        port.mode = Mode.DRY_RUN;

        SyncStatus status = service(T0).sync(bodyId);

        assertThat(status.state()).isEqualTo("DRY_RUN");
        assertThat(status.plannedChanges()).isEqualTo(1);
        assertThat(port.applyCalls).isZero();
    }

    @Test
    void anOrganWithoutAGroupHasNothingToSync() {
        long other = board("slaskie").getId();
        jdbc.update("UPDATE bodies SET email = NULL WHERE id = ?", other);

        assertThat(service(T0).sync(other).state()).isEqualTo("NO_GROUPS");
        assertThat(port.applyCalls).isZero();
    }

    @Test
    void theReportNamesTheMembersTheGroupIsMissing() {
        TMember member = newMember("Ala", "Nowak", "mazowieckie");
        jdbc.update("UPDATE members SET domain_email = 'new.person@example.org' WHERE id = ?", member.getId());

        SyncReport report = service(T0).report(bodyId);

        assertThat(report.compared()).isTrue();
        assertThat(report.groups()).hasSize(1);
        assertThat(report.groups().getFirst().toAdd()).containsExactly("Ala Nowak");
    }

    @Test
    void markPendingStaysPendingUntilTheNextSyncAndKeepsTheFirstTimestamp() {
        service(T0).markPending(bodyId);
        service(T0.plusSeconds(60)).markPending(bodyId);

        SyncStatus pending = service(T0).status(bodyId);
        assertThat(pending.state()).isEqualTo("PENDING");
        assertThat(pending.pendingSince()).isEqualTo(T0);

        service(T0.plusSeconds(90)).sync(bodyId);
        assertThat(service(T0).status(bodyId).pendingSince()).isNull();
    }
}
