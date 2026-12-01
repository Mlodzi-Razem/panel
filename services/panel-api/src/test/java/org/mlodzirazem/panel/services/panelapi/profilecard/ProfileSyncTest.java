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

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.bodies.BodyMembershipChanged;
import org.mlodzirazem.panel.services.panelapi.bodies.BodyMembershipService;
import org.mlodzirazem.panel.services.panelapi.directory.mock.InMemoryProfileSyncPort;
import org.mlodzirazem.panel.services.panelapi.directory.sync.ProfileSyncPort.RemoteProfile;
import org.mlodzirazem.panel.services.panelapi.directory.sync.ProfileSyncProperties;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembership;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.profilecard.ProfileSyncService.State;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
    "panel.google.profile-sync.provider=memory",
    "panel.google.profile-sync.enabled=true",
    "panel.google.profile-sync.dry-run=false"
})
@PostgresTest
class ProfileSyncTest extends DomainTestSupport {
    private final LocalDate today = LocalDate.now();

    @Autowired
    ProfileSyncService sync;

    @Autowired
    ProfileCardService cards;

    @Autowired
    InMemoryProfileSyncPort directory;

    @Autowired
    BodyMembershipService memberships;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    JdbcClient client;

    @Autowired
    TransactionTemplate transactions;

    private RemoteProfile remote(TMember member) {
        return directory.read(member.getDomainEmail()).orElseThrow();
    }

    /**
     * A new member is mirrored by the listener as soon as the primary district is set (as in production); wait for that
     * to settle, so that the explicit synchronisations below are the only changes left.
     */
    private TMember member(String first, String last, String slug) throws InterruptedException {
        TMember member = newMember(first, last, slug);

        assertThat(await(() -> "Członek".equals(remote(member).title()))).isTrue();

        return member;
    }

    private static String label(TBodyMembership bm) {
        return bm.getMemberType().getName() + " " + bm.getBody().getName();
    }

    @Test
    void aMandateBecomesTheTitleAndTheDistrictBecomesTheDepartmentAndOffice() throws InterruptedException {
        TMember member = member("Ala", "Sekretarz", "mazowieckie");
        TBodyMembership seat = grant(member, body("press-spokesperson"), "SPOKESPERSON");

        assertThat(sync.sync(member.getId()).state()).isEqualTo(State.SYNCED);

        RemoteProfile card = remote(member);
        assertThat(card.title()).isEqualTo(label(seat));
        assertThat(card.department()).isEqualTo(district("mazowieckie").getName());
        assertThat(card.buildingId()).isEqualTo("okreg-" + district("mazowieckie").getId());
        assertThat(directory.buildings()).containsEntry("okreg-" + district("mazowieckie").getId(),
            district("mazowieckie").getName());
    }

    @Test
    void severalFunctionsAreJoinedAndAMemberWithoutOneIsJustAMember() throws InterruptedException {
        TMember busy = member("Basia", "Wielofunkcyjna", "slaskie");
        TBodyMembership first = grant(busy, body("press-spokesperson"), "SPOKESPERSON", today.minusYears(2), null);
        TBodyMembership second = grant(busy, body("audit-commission"), "MEMBER", today.minusYears(1), null);
        TMember plain = member("Cezary", "Zwykly", "slaskie");

        sync.sync(busy.getId());
        sync.sync(plain.getId());

        assertThat(remote(busy).title()).isEqualTo(label(first) + " · " + label(second));
        assertThat(remote(plain).title()).isEqualTo("Członek");
    }

    @Test
    void anUnchangedCardIsNotWrittenAgainAndABuildingIsCreatedOnce() throws InterruptedException {
        int buildings = directory.buildingWrites();
        int writes = directory.userWrites();

        // the listener mirrors both new members: two card writes, one building for their district
        TMember one = member("Dana", "Pierwsza", "pomorskie");
        TMember two = member("Edyta", "Druga", "pomorskie");
        assertThat(directory.buildingWrites() - buildings).isEqualTo(1);
        assertThat(directory.userWrites() - writes).isEqualTo(2);

        assertThat(sync.sync(one.getId()).state()).isEqualTo(State.UNCHANGED);
        assertThat(sync.sync(two.getId()).state()).isEqualTo(State.UNCHANGED);
        assertThat(sync.reconcileAll().failed()).isZero();
        assertThat(directory.userWrites() - writes).isEqualTo(2);
        assertThat(directory.buildingWrites() - buildings).isEqualTo(1);
    }

    @Test
    void endingTheMandateTurnsTheTitleBackIntoMemberThroughTheListener() throws InterruptedException {
        TMember member = member("Felicja", "Koniec", "lubelskie");
        TBodyMembership seat = grant(member, body("press-spokesperson"), "SPOKESPERSON", today.minusYears(1), null);
        sync.sync(member.getId());
        assertThat(remote(member).title()).isEqualTo(label(seat));

        memberships.end(seat.getId(), today.minusDays(1), "Uchwała ZK 1/2026");

        assertThat(await(() -> "Członek".equals(remote(member).title()))).isTrue();
    }

    @Test
    void aGrantedMandateReachesGoogleThroughTheListener() throws InterruptedException {
        TMember member = member("Grazyna", "Nadanie", "opolskie");
        TBodyMembership seat = grant(member, body("press-spokesperson"), "SPOKESPERSON");

        events.publishEvent(new BodyMembershipChanged(BodyMembershipChanged.Change.CREATED, seat.getId(), member.getId(),
            seat.getBody().getId(), seat.getMemberType().getId(), seat.getValidFrom(), null));

        assertThat(await(() -> label(seat).equals(remote(member).title()))).isTrue();
    }

    @Test
    void theAuditNamesTheChangedFieldsButNeverTheirValues() throws InterruptedException {
        TMember member = member("Halina", "Audyt", "wielkopolskie");
        int before = auditCount(ProfileSyncService.AUDIT_OPERATION);
        TBodyMembership seat = grant(member, body("press-spokesperson"), "SPOKESPERSON");

        sync.sync(member.getId());
        sync.sync(member.getId());

        assertThat(auditCount(ProfileSyncService.AUDIT_OPERATION) - before).isEqualTo(1);
        String payload = auditPayloads(ProfileSyncService.AUDIT_OPERATION);
        assertThat(payload).contains("title", "department", "office");
        assertThat(payload).doesNotContain(label(seat)).doesNotContain(district("wielkopolskie").getName());
    }

    @Test
    void dryRunReportsTheDifferenceAndWritesNothing() throws InterruptedException {
        TMember member = member("Irena", "Sucha", "podlaskie");
        int audits = auditCount(ProfileSyncService.AUDIT_OPERATION);
        InMemoryProfileSyncPort dry = new InMemoryProfileSyncPort(new ProfileSyncProperties(true, true, "memory", " · ",
            "Członek", 200, "okreg-", "0", "0 45 1 * * *"));
        ProfileSyncService service = new ProfileSyncService(cards, dry, auditLog(), client, transactions);

        ProfileSyncService.Outcome outcome = service.sync(member.getId());

        assertThat(outcome.state()).isEqualTo(State.DRY_RUN);
        assertThat(outcome.fields()).containsExactly("title", "department", "office");
        assertThat(dry.userWrites()).isZero();
        assertThat(dry.buildingWrites()).isZero();
        assertThat(auditCount(ProfileSyncService.AUDIT_OPERATION)).isEqualTo(audits);
    }

    @Test
    void aTooLongTitleIsCutWithAnEllipsis() {
        String longTitle = "x".repeat(300);

        String cut = cards.limit(longTitle);

        assertThat(cut).hasSize(200).endsWith("…");
        assertThat(cards.limit("krótki")).isEqualTo("krótki");
    }

    @Autowired
    org.mlodzirazem.panel.services.panelapi.audit.AuditLog auditLogBean;

    private org.mlodzirazem.panel.services.panelapi.audit.AuditLog auditLog() {
        return auditLogBean;
    }

    private static boolean await(BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            if (condition.getAsBoolean()) {
                return true;
            }
            Thread.sleep(100);
        }
        return false;
    }
}
