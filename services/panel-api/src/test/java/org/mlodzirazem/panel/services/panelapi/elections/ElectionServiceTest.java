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
package org.mlodzirazem.panel.services.panelapi.elections;

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.bodies.AssignMembership;
import org.mlodzirazem.panel.services.panelapi.bodies.BodyMembershipService;
import org.mlodzirazem.panel.services.panelapi.bodies.FunctionViolation;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.DomainException;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.springframework.beans.factory.annotation.Autowired;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ElectionServiceTest extends ElectionTestBase {
    @Autowired
    BodyMembershipService bodyMemberships;

    private static void assertCode(ThrowingCallable call, Class<? extends DomainException> type, String code) {
        assertThatThrownBy(call).isInstanceOf(type).hasFieldOrPropertyWithValue("code", code);
    }

    private Candidacy submit(Election election, TMember candidate) {
        long question = elections.questions(election.id()).getFirst().id();

        return elections.submitCandidacy(election.id(), candidacy(question, candidate, ParityGroup.NON_FEMALE),
            chair.getId());
    }

    private VerifyCandidacy accept() {
        return new VerifyCandidacy(VerificationDecision.ACCEPTED, "KKW/7/2026", null);
    }

    @Test
    void bodyAndSupplementaryElectionsCanBeNationalAndDraftScopeCanBeCleared() {
        for (ElectionKind kind : List.of(ElectionKind.BODY, ElectionKind.SUPPLEMENTARY)) {
            Election national = elections.createDraft(new NewElection("Krajowe", kind, null, kkw.getId(), "KKW/90/2026"), chair.getId());
            assertThat(national.districtBodyId()).isNull();
            Election district = elections.createDraft(new NewElection("Okregowe", kind, district("mazowieckie").getId(), kkw.getId(), "KKW/91/2026"), chair.getId());
            Election changed = elections.updateDraft(district.id(), new UpdateElection(null, null, null, true), chair.getId());
            assertThat(changed.districtBodyId()).isNull();
        }
    }

    @Test
    void anElectionRunsFromDraftToReadyAndEveryStepIsAnEvent() {
        Election election = nominationsOpen();

        assertThat(election.state()).isEqualTo(ElectionState.NOMINATIONS_OPEN);
        assertThat(election.trusteeThreshold()).isEqualTo(2);

        Candidacy candidacy = submit(election, kandydat);
        assertThat(candidacy.warnings()).isEmpty();
        assertThat(candidacy.consentAt()).isNull();

        assertThat(elections.recordConsent(election.id(), candidacy.id(), kandydat.getId()).consentAt()).isNotNull();

        move(election.id(), ElectionState.VERIFICATION);
        Candidacy decided = elections.verifyCandidacy(election.id(), candidacy.id(), accept(), chair.getId());

        assertThat(decided.decision()).isEqualTo(VerificationDecision.ACCEPTED);
        assertThat(decided.decisionReference()).isEqualTo("KKW/7/2026");
        assertThat(move(election.id(), ElectionState.READY).state()).isEqualTo(ElectionState.READY);

        assertThat(elections.events(election.id()).stream().map(ElectionEvent::type).toList())
            .containsExactly("DRAFT_CREATED", "SCHEDULE_SET", "QUESTIONS_SET", "PARAMETERS_SET", "TRUSTEES_SET",
                "NOMINATIONS_OPENED",
                "CANDIDACY_SUBMITTED", "CANDIDACY_CONSENTED", "VERIFICATION_STARTED", "CANDIDACY_VERIFIED",
                "ROLL_FROZEN", "MARKED_READY");
    }

    @Test
    void eventPayloadsCarryFieldNamesOnly() {
        Election election = nominationsOpen();
        submit(election, kandydat);

        String payloads = String.join("\n", jdbc.queryForList(
            "SELECT payload::text FROM election_events WHERE election_id = ?", String.class, election.id()));

        assertThat(payloads).contains("\"fields\"").doesNotContain("Kamil").doesNotContain("Kandydat")
                            .doesNotContain("example.org").doesNotContain("KKW/1/2026");
        assertThat(elections.events(election.id()).getFirst().fields()).contains("title", "kind", "decisionReference");
    }

    @Test
    void theStateMachineRefusesSkippedStepsAndMissingPreparation() {
        Election election = draft();

        assertCode(() -> move(election.id(), ElectionState.VERIFICATION), ConflictException.class,
            "ELECTION_TRANSITION_INVALID");
        assertCode(() -> move(election.id(), ElectionState.VOTING), RuleViolationException.class,
            "TRANSITION_NOT_AVAILABLE");
        assertCode(() -> move(election.id(), ElectionState.NOMINATIONS_OPEN), RuleViolationException.class,
            "SCHEDULE_INCOMPLETE");

        elections.setSchedule(election.id(), new ScheduleChange(schedule(), null, null), chair.getId());
        assertCode(() -> move(election.id(), ElectionState.NOMINATIONS_OPEN), RuleViolationException.class,
            "PARAMETERS_MISSING");

        elections.setParameters(election.id(), parameters(), chair.getId());
        assertCode(() -> move(election.id(), ElectionState.NOMINATIONS_OPEN), RuleViolationException.class,
            "TRUSTEES_NOT_SET");

        elections.setTrustees(election.id(), trusteeIds(), chair.getId());
        assertThat(move(election.id(), ElectionState.NOMINATIONS_OPEN).state()).isEqualTo(ElectionState.NOMINATIONS_OPEN);
    }

    @Test
    void draftOnlyOperationsAreRefusedAfterTheDraft() {
        Election election = nominationsOpen();

        assertCode(() -> elections.setParameters(election.id(), new SetParameters(board("mazowieckie").getId(), 2, 5,
            LocalDate.now(), false, null, null, "korekta", "KKW/9/2026"), chair.getId()), ConflictException.class,
            "ELECTION_NOT_DRAFT");
        assertCode(() -> elections.updateDraft(election.id(), new UpdateElection("Inny tytul", null, null),
            chair.getId()), ConflictException.class, "ELECTION_NOT_DRAFT");
        assertCode(() -> elections.setSchedule(election.id(), new ScheduleChange(schedule(), null, null), chair.getId()),
            RuleViolationException.class, "CHANGE_REASON_REQUIRED");
        assertThat(elections.setSchedule(election.id(), new ScheduleChange(schedule(), "przesuniecie", "KKW/8/2026"),
            chair.getId()).schedule().complete()).isTrue();
    }

    @Test
    void nominationsAreAcceptedOnlyWhileTheyAreOpen() {
        Election election = preparedDraft();
        long question = elections.questions(election.id()).getFirst().id();

        assertCode(() -> elections.submitCandidacy(election.id(), candidacy(question, kandydat, ParityGroup.FEMALE),
            chair.getId()), ConflictException.class, "ELECTION_NOT_ACCEPTING_NOMINATIONS");

        move(election.id(), ElectionState.NOMINATIONS_OPEN);
        move(election.id(), ElectionState.VERIFICATION);

        assertCode(() -> elections.submitCandidacy(election.id(), candidacy(question, kandydat, ParityGroup.FEMALE),
            chair.getId()), ConflictException.class, "ELECTION_NOT_ACCEPTING_NOMINATIONS");
    }

    @Test
    void cancellingNeedsAReasonAndAReferenceAndIsFinal() {
        Election election = draft();

        assertCode(() -> move(election.id(), ElectionState.CANCELLED), RuleViolationException.class,
            "CHANGE_REASON_REQUIRED");

        Election cancelled = elections.transition(election.id(),
            new ElectionTransition(ElectionState.CANCELLED, "brak kandydatow", "KKW/9/2026"), chair.getId());

        assertThat(cancelled.state()).isEqualTo(ElectionState.CANCELLED);
        assertCode(() -> move(election.id(), ElectionState.NOMINATIONS_OPEN), ConflictException.class,
            "ELECTION_TRANSITION_INVALID");
        assertThat(jdbc.queryForObject("SELECT reason FROM election_events WHERE election_id = ? AND event_type = 'CANCELLED'",
            String.class, election.id())).isEqualTo("brak kandydatow");
    }

    @Test
    void theElectionNeedsAnActualCommissionBody() {
        assertCode(() -> elections.createDraft(new NewElection("Wybory", ElectionKind.BODY, null,
            body("national-board").getId(), "KKW/1/2026"), chair.getId()), RuleViolationException.class,
            "KKW_BODY_INVALID");
        assertCode(() -> elections.createDraft(new NewElection("Wybory", ElectionKind.DISTRICT_ASSEMBLY, null,
            kkw.getId(), "KKW/1/2026"), chair.getId()), RuleViolationException.class, "DISTRICT_REQUIRED");
        assertThat(elections.createDraft(new NewElection("Wybory do ZO", ElectionKind.BODY, district("slaskie").getId(),
            kkw.getId(), "KKW/1/2026"), chair.getId()).districtBodyId()).isEqualTo(district("slaskie").getId());
        assertThat(elections.createDraft(new NewElection("Wybory okregu", ElectionKind.DISTRICT_ASSEMBLY,
            district("slaskie").getId(), kkw.getId(), "KKW/1/2026"), chair.getId()).districtBodyId())
            .isEqualTo(district("slaskie").getId());
    }

    @Test
    void trusteesAreThreeCommissionMembersAndNobodyIsACredentialAuthority() {
        Election election = draft();

        assertCode(() -> elections.setTrustees(election.id(), List.of(chair.getId(), vice.getId()), chair.getId()),
            RuleViolationException.class, "TRUSTEES_COUNT_INVALID");
        assertCode(() -> elections.setTrustees(election.id(), List.of(chair.getId(), vice.getId(), kandydat.getId()),
            chair.getId()), RuleViolationException.class, "TRUSTEE_NOT_COMMISSION_MEMBER");

        List<ElectionTrustee> trustees = elections.setTrustees(election.id(),
            List.of(secretary.getId(), chair.getId(), vice.getId()), chair.getId());

        assertThat(trustees).hasSize(3);
        assertThat(trustees.stream().filter(t -> t.role() == TrusteeRole.TRUSTEE).map(ElectionTrustee::memberId))
            .containsExactlyInAnyOrder(chair.getId(), vice.getId(), secretary.getId());
        assertThat(trustees.stream().filter(t -> t.role() == TrusteeRole.CREDENTIAL_AUTHORITY)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM election_trustees WHERE election_id = ?", Integer.class,
            election.id())).isEqualTo(3);

        elections.setTrustees(election.id(), List.of(chair.getId(), vice.getId(), commissionMember.getId()),
            chair.getId());
        assertThat(elections.trustees(election.id())).hasSize(3);
        assertThat(elections.trustees(election.id()).stream().map(ElectionTrustee::memberId))
            .doesNotContain(secretary.getId());
    }

    @Test
    void theItProxyCannotBeATrusteeEvenWithAnOlderMandate() {
        TMember proxy = newMember("Ida", "Informatyk", "mazowieckie");
        grant(proxy, body("national-it-proxy"), "PROXY");
        grant(proxy, kkw, "MEMBER");
        Election election = draft();

        assertCode(() -> elections.setTrustees(election.id(), List.of(chair.getId(), vice.getId(), proxy.getId()),
            chair.getId()), RuleViolationException.class, "TRUSTEE_IS_IT_PROXY");
    }

    @Test
    void trusteesAreFrozenOnceTheElectionIsReady() {
        Election election = nominationsOpen();
        move(election.id(), ElectionState.VERIFICATION);
        move(election.id(), ElectionState.READY);

        assertCode(() -> elections.setTrustees(election.id(), trusteeIds(), chair.getId()), ConflictException.class,
            "ELECTION_TRUSTEES_LOCKED");
    }

    @Test
    void aCommissionMemberMayStandAndIsExcludedFromTheTrustees() {
        Election election = nominationsOpen();

        submit(election, vice);

        assertThat(elections.candidacies(election.id())).hasSize(1);
        assertThat(elections.isCommissionMember(election.id(), vice.getId())).isTrue();
        assertThat(elections.isCommissionMember(election.id(), kandydat.getId())).isFalse();

        List<ElectionTrustee> trustees = elections.trustees(election.id());

        assertThat(trustees.stream().filter(t -> t.role() == TrusteeRole.TRUSTEE).map(ElectionTrustee::memberId))
            .containsExactlyInAnyOrder(chair.getId(), secretary.getId(), commissionMember.getId());
        assertThat(elections.get(election.id()).trusteeThreshold()).isEqualTo(2);
        assertThat(elections.events(election.id()).stream().map(ElectionEvent::type).toList())
            .contains("TRUSTEE_EXCLUDED", "TRUSTEES_APPOINTED");
    }

    @Test
    void withTooFewCommissionMembersLeftTheTrusteesAreCleared() {
        Election election = nominationsOpen();

        submit(election, vice);
        submit(election, secretary);

        assertThat(elections.trustees(election.id())).isEmpty();
        assertCode(() -> elections.appointTrustees(election.id(), chair.getId()), RuleViolationException.class,
            "NOT_ENOUGH_TRUSTEES");
    }

    @Test
    void threeTrusteesAreAppointedFromAFiveMemberCommissionWithTwoOfThree() {
        TMember fifth = newMember("Ewa", "Piata", "mazowieckie");
        grant(fifth, kkw, "MEMBER");
        Election election = preparedDraft();

        List<ElectionTrustee> trustees = elections.appointTrustees(election.id(), chair.getId());

        assertThat(trustees.stream().filter(t -> t.role() == TrusteeRole.TRUSTEE)).hasSize(3);
        assertThat(elections.get(election.id()).trusteeThreshold()).isEqualTo(2);
        assertThat(trustees.stream().filter(t -> t.role() == TrusteeRole.CREDENTIAL_AUTHORITY)).isEmpty();
        assertThat(move(election.id(), ElectionState.NOMINATIONS_OPEN).state())
            .isEqualTo(ElectionState.NOMINATIONS_OPEN);
    }

    @Test
    void aCandidateCannotBecomeATrusteeOfTheSameElection() {
        Election election = nominationsOpen();
        TMember late = newMember("Lena", "Pozna", "mazowieckie");
        submit(election, late);
        grant(late, kkw, "MEMBER");

        assertCode(() -> elections.setTrustees(election.id(), List.of(chair.getId(), vice.getId(), late.getId()),
            chair.getId()), RuleViolationException.class, "TRUSTEE_IS_CANDIDATE");
    }

    @Test
    void aCandidateWithAForbiddenPairMandateIsAllowedWithAStoredWarning() {
        TMember zkMember = newMember("Zofia", "Zarzad", "mazowieckie");
        grant(zkMember, body("national-board"), "MEMBER");
        Election election = nominationsOpen();

        Candidacy candidacy = submit(election, zkMember);

        assertThat(candidacy.warnings()).hasSize(1);
        assertThat(candidacy.warnings().getFirst().code()).isEqualTo(CandidacyWarning.INCOMPATIBLE_MEMBERSHIP);
        assertThat(candidacy.warnings().getFirst().bodyId()).isEqualTo(body("national-board").getId());
        assertThat(elections.candidacies(election.id()).getFirst().warnings()).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM body_memberships WHERE member_id = ?", Integer.class,
            zkMember.getId())).isEqualTo(1);

        move(election.id(), ElectionState.VERIFICATION);
        elections.recordConsent(election.id(), candidacy.id(), zkMember.getId());
        assertThat(elections.verifyCandidacy(election.id(), candidacy.id(), accept(), chair.getId()).decision())
            .isEqualTo(VerificationDecision.ACCEPTED);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM body_memberships WHERE member_id = ? AND valid_to IS NOT NULL",
            Integer.class, zkMember.getId())).isZero();
    }

    @Test
    void aCandidateStandsOncePerQuestionAndMustBeAMember() {
        Election election = nominationsOpen();
        submit(election, kandydat);

        assertCode(() -> submit(election, kandydat), ConflictException.class, "CANDIDACY_EXISTS");

        TMember removed = newMember("Rafal", "Usuniety", "mazowieckie");
        jdbc.update("UPDATE members SET status = 'REMOVED' WHERE id = ?", removed.getId());
        assertCode(() -> submit(election, removed), RuleViolationException.class, "CANDIDATE_NOT_ELIGIBLE");
    }

    @Test
    void onlyTheCandidateGivesTheConsentAndOnlyOnce() {
        Election election = nominationsOpen();
        Candidacy candidacy = submit(election, kandydat);

        assertThatThrownBy(() -> elections.recordConsent(election.id(), candidacy.id(), chair.getId()))
            .isInstanceOf(ForbiddenException.class);

        elections.recordConsent(election.id(), candidacy.id(), kandydat.getId());

        assertCode(() -> elections.recordConsent(election.id(), candidacy.id(), kandydat.getId()),
            ConflictException.class, "CONSENT_ALREADY_RECORDED");
    }

    @Test
    void theVerificationDecisionIsGuardedAndFinal() {
        Election election = nominationsOpen();
        Candidacy candidacy = submit(election, kandydat);

        assertCode(() -> elections.verifyCandidacy(election.id(), candidacy.id(), accept(), chair.getId()),
            ConflictException.class, "ELECTION_NOT_IN_VERIFICATION");

        move(election.id(), ElectionState.VERIFICATION);

        assertCode(() -> elections.verifyCandidacy(election.id(), candidacy.id(), accept(), chair.getId()),
            RuleViolationException.class, "CANDIDATE_CONSENT_MISSING");
        assertCode(() -> elections.verifyCandidacy(election.id(), candidacy.id(),
            new VerifyCandidacy(VerificationDecision.REJECTED, "KKW/10/2026", null), chair.getId()),
            RuleViolationException.class, "REASON_REQUIRED");
        assertThatThrownBy(() -> elections.verifyCandidacy(election.id(), candidacy.id(),
            new VerifyCandidacy(VerificationDecision.REJECTED, " ", "powod"), chair.getId()))
            .isInstanceOf(DomainException.class).hasFieldOrPropertyWithValue("code", "DECISION_REFERENCE_REQUIRED");
        assertCode(() -> move(election.id(), ElectionState.READY), RuleViolationException.class,
            "UNDECIDED_CANDIDACIES");

        Candidacy rejected = elections.verifyCandidacy(election.id(), candidacy.id(),
            new VerifyCandidacy(VerificationDecision.REJECTED, "KKW/10/2026", "brak spelnienia warunkow"),
            chair.getId());

        assertThat(rejected.decision()).isEqualTo(VerificationDecision.REJECTED);
        assertCode(() -> elections.verifyCandidacy(election.id(), candidacy.id(), accept(), chair.getId()),
            ConflictException.class, "CANDIDACY_ALREADY_DECIDED");
        assertThat(move(election.id(), ElectionState.READY).state()).isEqualTo(ElectionState.READY);
    }

    @Test
    void theItProxyAndACommissionMemberCannotHoldBothMandates() {
        TMember proxy = newMember("Ida", "Informatyk", "mazowieckie");
        grant(proxy, body("national-it-proxy"), "PROXY");
        long commissionType = memberType(BodyKind.ELECTORAL_COMMISSION, "MEMBER").getId();

        assertThat(violationCodes(new AssignMembership(proxy.getId(), kkw.getId(), commissionType, LocalDate.now(),
            null))).contains(FunctionViolation.Code.INCOMPATIBLE_MEMBERSHIP);

        long proxyType = memberType(BodyKind.NATIONAL_IT_PROXY, "PROXY").getId();

        assertThat(violationCodes(new AssignMembership(commissionMember.getId(), body("national-it-proxy").getId(),
            proxyType, LocalDate.now(), null))).contains(FunctionViolation.Code.INCOMPATIBLE_MEMBERSHIP);
    }

    private List<FunctionViolation.Code> violationCodes(AssignMembership request) {
        return bodyMemberships.check(request).violations().stream().map(FunctionViolation::code).toList();
    }
}
