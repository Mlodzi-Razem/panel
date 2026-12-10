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
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.DomainException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembership;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ElectionParityTest extends ElectionTestBase {
    @Autowired
    ElectionResultService results;

    private static void assertCode(ThrowingCallable call, Class<? extends DomainException> type, String code) {
        assertThatThrownBy(call).isInstanceOf(type).hasFieldOrPropertyWithValue("code", code);
    }

    private SetParameters parameters(long bodyId, int toFill, Integer full, LocalDate rollDate) {
        return new SetParameters(bodyId, toFill, full, rollDate, false, null, null, null, null);
    }

    private List<String> eventTypes(long electionId) {
        return elections.events(electionId).stream().map(ElectionEvent::type).toList();
    }

    @Test
    void parametersAreFreeInTheDraftAndCorrectedLaterOnlyWithAReasonAndAReference() {
        Election election = draft();
        long board = board("mazowieckie").getId();

        Election set = elections.setParameters(election.id(), parameters(board, 3, 5, LocalDate.now()), chair.getId());

        assertThat(set.parameters()).isNotNull();
        assertThat(set.parameters().seatsToFill()).isEqualTo(3);
        assertThat(set.parameters().tieRule()).isEqualTo(TieRule.KKW_DECISION);
        assertThat(set.parameters().blankVote()).isFalse();
        assertThat(set.parameters().minTurnoutPercent()).isNull();

        elections.setParameters(election.id(), parameters(board, 2, 5, LocalDate.now()), chair.getId());
        assertThat(elections.setParameters(election.id(), parameters(board, 2, 5, LocalDate.now()), chair.getId())
                            .parameters().seatsToFill()).isEqualTo(2);

        elections.setParameters(election.id(), parameters(board, 3, 5, LocalDate.now()), chair.getId());
        elections.setSchedule(election.id(), new ScheduleChange(schedule(), null, null), chair.getId());
        elections.setTrustees(election.id(), trusteeIds(), chair.getId());
        move(election.id(), ElectionState.NOMINATIONS_OPEN);

        assertCode(() -> elections.setParameters(election.id(), parameters(board, 3, 5, LocalDate.now()),
            chair.getId()), RuleViolationException.class, "CHANGE_REASON_REQUIRED");
        assertCode(() -> elections.setParameters(election.id(), new SetParameters(board, 2, 5, LocalDate.now(), true,
            null, 50, "bledna liczba miejsc", "KKW/30/2026"), chair.getId()), ConflictException.class,
            "ELECTION_NOT_DRAFT");

        SetParameters correction = new SetParameters(board, 3, 5, LocalDate.now(), true, null, 50, "bledny prog",
            "KKW/30/2026");
        Election corrected = elections.setParameters(election.id(), correction, chair.getId());

        assertThat(corrected.parameters().seatsToFill()).isEqualTo(3);
        assertThat(corrected.parameters().blankVote()).isTrue();
        assertThat(eventTypes(election.id())).contains("PARAMETERS_SET", "PARAMETERS_CORRECTED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM election_parameter_revisions WHERE election_id = ?",
            Integer.class, election.id())).isEqualTo(4);
        assertThatThrownBy(() -> jdbc.update("UPDATE election_parameter_revisions SET seats_to_fill = 1"))
            .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM election_parameter_revisions"))
            .isInstanceOf(DataAccessException.class);
    }

    @Test
    void parametersAreValidatedAgainstTheOrgan() {
        Election election = draft();
        long board = board("mazowieckie").getId();
        long zk = body("national-board").getId();
        LocalDate today = LocalDate.now();

        assertCode(() -> elections.setParameters(election.id(), parameters(board, 2, null, today), chair.getId()),
            RuleViolationException.class, "SEATS_FULL_REQUIRED");
        assertCode(() -> elections.setParameters(election.id(), parameters(board, 6, 5, today), chair.getId()),
            RuleViolationException.class, "SEATS_INVALID");
        assertCode(() -> elections.setParameters(election.id(), parameters(board, 0, 5, today), chair.getId()),
            RuleViolationException.class, "SEATS_INVALID");
        assertCode(() -> elections.setParameters(election.id(), new SetParameters(board, 2, 5, null, false, null, null,
            null, null), chair.getId()), RuleViolationException.class, "ROLL_DATE_REQUIRED");
        assertCode(() -> elections.setParameters(election.id(), new SetParameters(board, 2, 5, today, null, null, null,
            null, null), chair.getId()), RuleViolationException.class, "BLANK_VOTE_REQUIRED");
        assertCode(() -> elections.setParameters(election.id(), new SetParameters(board, 2, 5, today, false, null, 101,
            null, null), chair.getId()), RuleViolationException.class, "TURNOUT_INVALID");
        assertCode(() -> elections.setParameters(election.id(), new SetParameters(null, 2, 5, today, false, null, null,
            null, null), chair.getId()), RuleViolationException.class, "TARGET_BODY_REQUIRED");

        Election national = nationalDraft();

        assertCode(() -> elections.setParameters(national.id(), parameters(zk, 2, 5, today), chair.getId()),
            RuleViolationException.class, "SEATS_FULL_MISMATCH");
        assertThat(elections.setParameters(national.id(), parameters(zk, 2, 7, today), chair.getId()).parameters()
                            .seatsFull()).isEqualTo(7);
    }

    @Test
    void onlyElectedOrgansOfTheRightScopeCanBeTheTarget() {
        Election district = draft();
        Election national = nationalDraft();
        LocalDate today = LocalDate.now();
        long board = board("mazowieckie").getId();
        long otherBoard = board("pomorskie").getId();
        long zk = body("national-board").getId();
        long districtOrgan = jdbc.queryForObject("SELECT b.id FROM bodies b JOIN body_templates t ON t.id = b.body_template_id"
            + " WHERE t.kind = 'DISTRICT' LIMIT 1", Long.class);

        assertCode(() -> elections.setParameters(district.id(), parameters(zk, 2, 7, today), chair.getId()),
            RuleViolationException.class, "TARGET_BODY_NOT_ELECTED");
        assertCode(() -> elections.setParameters(district.id(), parameters(otherBoard, 2, 5, today), chair.getId()),
            RuleViolationException.class, "TARGET_BODY_NOT_ELECTED");
        assertCode(() -> elections.setParameters(district.id(), parameters(districtOrgan, 2, 5, today), chair.getId()),
            RuleViolationException.class, "TARGET_BODY_NOT_ELECTED");
        assertCode(() -> elections.setParameters(national.id(), parameters(board, 2, 5, today), chair.getId()),
            RuleViolationException.class, "TARGET_BODY_NOT_ELECTED");
        assertThat(elections.setParameters(district.id(), parameters(board, 2, 5, today), chair.getId()).parameters())
            .isNotNull();
    }

    @Test
    void theParametersCreateTheOnlyQuestionAndFollowTheirChangesInTheDraft() {
        Election election = draft();
        long board = board("mazowieckie").getId();

        assertThat(elections.questions(election.id())).isEmpty();

        elections.setParameters(election.id(), parameters(board, 3, 5, LocalDate.now()), chair.getId());

        List<ElectionQuestion> questions = elections.questions(election.id());

        assertThat(questions).hasSize(1);
        assertThat(questions.getFirst().bodyId()).isEqualTo(board);
        assertThat(questions.getFirst().title()).isEqualTo(board("mazowieckie").getName());
        assertThat(questions.getFirst().seats()).isEqualTo(3);
        assertThat(questions.getFirst().maxChoices()).isEqualTo(3);
        assertThat(questions.getFirst().minChoices()).isZero();

        elections.setParameters(election.id(), parameters(board, 2, 5, LocalDate.now()), chair.getId());

        assertThat(elections.questions(election.id())).hasSize(1);
        assertThat(elections.questions(election.id()).getFirst().seats()).isEqualTo(2);
        assertThat(elections.questions(election.id()).getFirst().maxChoices()).isEqualTo(2);
        assertThat(eventTypes(election.id()).stream().filter("QUESTIONS_SET"::equals).count()).isEqualTo(2);
    }

    @Test
    void everyKindOfElectionNeedsItsParametersBeforeNominationsOpen() {
        Election national = nationalDraft();

        elections.setSchedule(national.id(), new ScheduleChange(schedule(), null, null), chair.getId());
        elections.setTrustees(national.id(), trusteeIds(), chair.getId());

        assertCode(() -> move(national.id(), ElectionState.NOMINATIONS_OPEN), RuleViolationException.class,
            "PARAMETERS_MISSING");

        elections.setParameters(national.id(), parameters(body("national-board").getId(), 2, 7, LocalDate.now()),
            chair.getId());

        assertThat(move(national.id(), ElectionState.NOMINATIONS_OPEN).state()).isEqualTo(ElectionState.NOMINATIONS_OPEN);
    }

    @Test
    void anElectionOrderedTooLateIsRefused() {
        TBody kkr = body("audit-commission");
        TMember late = newMember("Lena", "Pozna", "mazowieckie");
        grant(late, kkr, "MEMBER", LocalDate.now().minusYears(1), LocalDate.now().plusDays(20));
        Election election = nationalDraft();

        assertCode(() -> elections.setParameters(election.id(), parameters(kkr.getId(), 5, null, LocalDate.now()),
            chair.getId()), RuleViolationException.class, "ORDER_TOO_LATE");
    }

    @Test
    void theRollIsFrozenOnceFromTheEligibleMembers() {
        Election election = preparedDraft();

        assertCode(() -> elections.freezeRoll(election.id(), "KKW/3/2026", chair.getId()), ConflictException.class,
            "ROLL_NOT_AVAILABLE");

        move(election.id(), ElectionState.NOMINATIONS_OPEN);
        RollSummary roll = elections.freezeRoll(election.id(), "KKW/3/2026", chair.getId());

        assertThat(roll.policyCode()).isEqualTo("ORDINARY_ACTIVE_V1");
        assertThat(roll.decisionReference()).isEqualTo("KKW/3/2026");
        assertThat(elections.roll(election.id())).isNotNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM election_roll_entries e JOIN election_roll_snapshots s"
            + " ON s.id = e.snapshot_id WHERE s.election_id = ? AND e.login <> lower(e.login)", Integer.class,
            election.id())).isZero();
        assertCode(() -> elections.freezeRoll(election.id(), "KKW/4/2026", chair.getId()), ConflictException.class,
            "ROLL_ALREADY_FROZEN");
        assertThat(eventTypes(election.id())).contains("ROLL_FROZEN");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM election_roll_snapshots"))
            .isInstanceOf(DataAccessException.class);
    }

    @Test
    void theRollIsNotFrozenWhileAnEligibleVoterHasNoDomainAddress() {
        Election election = preparedDraft();
        move(election.id(), ElectionState.NOMINATIONS_OPEN);
        jdbc.update("UPDATE members SET domain_email = NULL WHERE id = ?", kandydat.getId());

        assertCode(() -> elections.freezeRoll(election.id(), "KKW/3/2026", chair.getId()),
            RuleViolationException.class, "ROLL_ADDRESS_MISSING");
        assertThat(elections.roll(election.id())).isNull();
        assertThat(elections.rollPreview(election.id()).missingAddress())
            .extracting(v -> v.memberId()).contains(kandydat.getId());
        assertThat(elections.rollPreview(election.id()).eligibleCount()).isPositive();
    }

    @Test
    void theRollCannotBeFrozenBeforeItsDateAndTheElectionNeedsItToBeReady() {
        Election election = draft();
        elections.setSchedule(election.id(), new ScheduleChange(schedule(), null, null), chair.getId());
        elections.setTrustees(election.id(), trusteeIds(), chair.getId());
        elections.setParameters(election.id(), parameters(board("mazowieckie").getId(), 3, 5, LocalDate.now().plusDays(3)),
            chair.getId());
        elections.transition(election.id(), new ElectionTransition(ElectionState.NOMINATIONS_OPEN, null, null),
            chair.getId());
        elections.transition(election.id(), new ElectionTransition(ElectionState.VERIFICATION, null, null),
            chair.getId());

        assertCode(() -> elections.freezeRoll(election.id(), "KKW/3/2026", chair.getId()),
            RuleViolationException.class, "ROLL_DATE_IN_FUTURE");
        assertCode(() -> elections.transition(election.id(), new ElectionTransition(ElectionState.READY, null, null),
            chair.getId()), RuleViolationException.class, "ROLL_NOT_FROZEN");
    }

    @Test
    void mandateParityIsAppendOnlyAndACorrectionNeedsAReason() {
        TBodyMembership mandate = grant(kandydat, board("mazowieckie"), "MEMBER");

        assertThatThrownBy(() -> elections.declareMandateParity(mandate.getId(), ParityGroup.FEMALE, " ", null,
            chair.getId())).isInstanceOf(DomainException.class)
                           .hasFieldOrPropertyWithValue("code", "DECISION_REFERENCE_REQUIRED");

        MandateParity first = elections.declareMandateParity(mandate.getId(), ParityGroup.FEMALE, "KKW/5/2026", null,
            chair.getId());

        assertThat(first.group()).isEqualTo(ParityGroup.FEMALE);
        assertThat(first.source()).isEqualTo("KKW_ENTRY");
        assertCode(() -> elections.declareMandateParity(mandate.getId(), ParityGroup.FEMALE, "KKW/6/2026", "x",
            chair.getId()), ConflictException.class, "PARITY_ALREADY_DECLARED");
        assertCode(() -> elections.declareMandateParity(mandate.getId(), ParityGroup.NON_FEMALE, "KKW/6/2026", null,
            chair.getId()), RuleViolationException.class, "CHANGE_REASON_REQUIRED");

        MandateParity corrected = elections.declareMandateParity(mandate.getId(), ParityGroup.NON_FEMALE, "KKW/6/2026",
            "bledny wpis", chair.getId());

        assertThat(corrected.group()).isEqualTo(ParityGroup.NON_FEMALE);
        assertThat(elections.mandateParities(board("mazowieckie").getId())).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM mandate_parity_declarations", Integer.class)).isEqualTo(2);
        assertThatThrownBy(() -> jdbc.update("UPDATE mandate_parity_declarations SET parity_group = 'FEMALE'"))
            .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM mandate_parity_declarations"))
            .isInstanceOf(DataAccessException.class);
        jdbc.update("TRUNCATE TABLE mandate_parity_declarations");
    }

    @Test
    void aCandidacyWithoutAParityGroupIsRefusedAndTheGroupIsStored() {
        Election election = nominationsOpen();
        long question = elections.questions(election.id()).getFirst().id();

        assertCode(() -> elections.submitCandidacy(election.id(), new NewCandidacy(question, kandydat.getId(), null),
            chair.getId()), RuleViolationException.class, "PARITY_DECLARATION_REQUIRED");

        Candidacy stored = elections.submitCandidacy(election.id(), candidacy(question, kandydat, ParityGroup.FEMALE),
            chair.getId());

        assertThat(stored.parityGroup()).isEqualTo(ParityGroup.FEMALE);
        assertThatThrownBy(() -> jdbc.update("UPDATE election_candidacies SET parity_group = 'NON_FEMALE'"))
            .isInstanceOf(DataAccessException.class);
        assertThat(elections.events(election.id()).toString()).doesNotContain("FEMALE");
    }

    private Election supplementaryDraft(TBody organ, int vacancies, long memberTypeId) {
        Election election = elections.createDraft(new NewElection("Wybory uzupelniajace", ElectionKind.SUPPLEMENTARY,
            null, kkw.getId(), "KKW/20/2026"), chair.getId());

        elections.setSchedule(election.id(), new ScheduleChange(schedule(), null, null), chair.getId());
        elections.setParameters(election.id(), parameters(organ.getId(), vacancies, null, LocalDate.now()),
            chair.getId());
        elections.setTrustees(election.id(), trusteeIds(), chair.getId());

        return elections.get(election.id());
    }

    private Map<TMember, ParityGroup> remainingOfKkr(TBody kkr, ParityGroup... groups) {
        Map<TMember, ParityGroup> remaining = new LinkedHashMap<>();
        String[] names = {"Alicja", "Barbara", "Celina", "Dorota", "Eryka"};
        int i = 0;

        for (ParityGroup group : groups) {
            remaining.put(newMember(names[i], "Pozostala", "mazowieckie"), group);
            i++;
        }

        remaining.forEach((member, group) -> grant(member, kkr, "MEMBER"));

        return remaining;
    }

    private void declareAll(TBody kkr, Map<TMember, ParityGroup> remaining) {
        for (TBodyMembership mandate : bodyMembershipRepository.findActiveByBodyId(kkr.getId(), LocalDate.now())) {
            ParityGroup group = remaining.entrySet().stream().filter(e -> e.getKey().getId().equals(
                mandate.getMember().getId())).map(Map.Entry::getValue).findFirst().orElseThrow();

            elections.declareMandateParity(mandate.getId(), group, "KKW/21/2026", null, chair.getId());
        }
    }

    @Test
    void aSupplementaryElectionNeedsEveryRemainingMandateToCarryAGroup() {
        TBody kkr = body("audit-commission");
        long type = memberType(BodyKind.AUDIT_COMMISSION, "MEMBER").getId();
        Map<TMember, ParityGroup> remaining = remainingOfKkr(kkr, ParityGroup.NON_FEMALE, ParityGroup.NON_FEMALE,
            ParityGroup.FEMALE);
        Election election = supplementaryDraft(kkr, 2, type);

        assertCode(() -> move(election.id(), ElectionState.NOMINATIONS_OPEN), RuleViolationException.class,
            "PARITY_DECLARATION_MISSING");
        assertThat(elections.parityOverview(election.id()).membersWithoutDeclaration()).hasSize(3);

        declareAll(kkr, remaining);
        ParityOverview overview = elections.parityOverview(election.id());

        assertThat(overview.membersWithoutDeclaration()).isEmpty();
        assertThat(overview.cap()).isEqualTo(3);
        assertThat(overview.remainingNonFemale()).isEqualTo(2);
        assertThat(overview.remainingFemale()).isEqualTo(1);
        assertThat(overview.unreachable()).isFalse();
        assertThat(move(election.id(), ElectionState.NOMINATIONS_OPEN).state()).isEqualTo(ElectionState.NOMINATIONS_OPEN);
        assertThat(eventTypes(election.id())).doesNotContain("PARITY_UNREACHABLE");
    }

    @Test
    void aRemainingCompositionAboveTheCapRaisesAWarningEvent() {
        TBody kkr = body("audit-commission");
        long type = memberType(BodyKind.AUDIT_COMMISSION, "MEMBER").getId();
        Map<TMember, ParityGroup> remaining = remainingOfKkr(kkr, ParityGroup.NON_FEMALE, ParityGroup.NON_FEMALE,
            ParityGroup.NON_FEMALE, ParityGroup.NON_FEMALE);
        Election election = supplementaryDraft(kkr, 1, type);

        declareAll(kkr, remaining);
        move(election.id(), ElectionState.NOMINATIONS_OPEN);

        assertThat(elections.parityOverview(election.id()).unreachable()).isTrue();
        assertThat(eventTypes(election.id())).contains("PARITY_UNREACHABLE");
    }

    @Test
    void aSupplementaryElectionFillsOnlyTheVacancies() {
        TBody kkr = body("audit-commission");
        remainingOfKkr(kkr, ParityGroup.NON_FEMALE, ParityGroup.NON_FEMALE, ParityGroup.FEMALE);
        Election election = elections.createDraft(new NewElection("Wybory uzupelniajace", ElectionKind.SUPPLEMENTARY,
            null, kkw.getId(), "KKW/20/2026"), chair.getId());

        assertCode(() -> elections.setParameters(election.id(), parameters(kkr.getId(), 3, null, LocalDate.now()),
            chair.getId()), RuleViolationException.class, "SEATS_EXCEED_VACANCIES");
    }

    @Test
    void theResultAllocatesSeatsUnderTheCapAndTheApprovalGrantsMandatesAndEndsAnotherPosition() {
        TBody kkr = body("audit-commission");
        long type = memberType(BodyKind.AUDIT_COMMISSION, "MEMBER").getId();
        Map<TMember, ParityGroup> remaining = remainingOfKkr(kkr, ParityGroup.NON_FEMALE, ParityGroup.NON_FEMALE,
            ParityGroup.FEMALE);
        Election election = supplementaryDraft(kkr, 2, type);
        declareAll(kkr, remaining);
        move(election.id(), ElectionState.NOMINATIONS_OPEN);

        TMember alpha = newMember("Alfa", "Pierwszy", "mazowieckie");
        TMember beta = newMember("Beta", "Drugi", "mazowieckie");
        TMember gamma = newMember("Gamma", "Trzecia", "mazowieckie");
        TBodyMembership zkMandate = grant(alpha, body("national-board"), "MEMBER");
        grant(newMember("Delta", "Zarzad", "mazowieckie"), body("national-board"), "MEMBER");
        long question = elections.questions(election.id()).getFirst().id();

        Candidacy a = elections.submitCandidacy(election.id(), candidacy(question, alpha, ParityGroup.NON_FEMALE),
            chair.getId());
        Candidacy b = elections.submitCandidacy(election.id(), candidacy(question, beta, ParityGroup.NON_FEMALE),
            chair.getId());
        Candidacy g = elections.submitCandidacy(election.id(), candidacy(question, gamma, ParityGroup.FEMALE),
            chair.getId());

        for (Candidacy candidacy : List.of(a, b, g)) {
            elections.recordConsent(election.id(), candidacy.id(), candidacy.candidateMemberId());
        }

        move(election.id(), ElectionState.VERIFICATION);

        for (Candidacy candidacy : List.of(a, b, g)) {
            elections.verifyCandidacy(election.id(), candidacy.id(),
                new VerifyCandidacy(VerificationDecision.ACCEPTED, "KKW/22/2026", null), chair.getId());
        }

        move(election.id(), ElectionState.READY);

        assertCode(() -> results.record(election.id(), new TallyInput(Map.of(), null, null), chair.getId()),
            ConflictException.class, "ELECTION_NOT_CLOSED");

        jdbc.update("UPDATE elections SET state = 'VOTING_CLOSED' WHERE id = ?", election.id());

        ElectionResult computed = results.record(election.id(), new TallyInput(Map.of(a.id(), 40, b.id(), 35, g.id(), 20),
            2, 90), chair.getId());

        assertThat(computed.status()).isEqualTo(ResultStatus.COMPUTED);
        assertThat(computed.unfilled()).isZero();
        assertThat(computed.parityCap()).isEqualTo(3);
        assertThat(computed.entries().stream().filter(e -> e.outcome() == ResultOutcome.ELECTED)
                           .map(ResultEntry::candidacyId)).containsExactlyInAnyOrder(a.id(), g.id());
        assertThat(computed.entries().stream().filter(e -> e.outcome() == ResultOutcome.SKIPPED_PARITY)
                           .map(ResultEntry::candidacyId)).containsExactly(b.id());
        assertThat(results.record(election.id(), new TallyInput(Map.of(), null, null), chair.getId()).entries())
            .hasSize(3);
        assertThatThrownBy(() -> jdbc.update("UPDATE election_result_entries SET votes = 1"))
            .isInstanceOf(DataAccessException.class);

        assertCode(() -> results.approve(election.id(), new ApproveResult(null, LocalDate.now(), Set.of()),
            chair.getId()), DomainException.class, "DECISION_REFERENCE_REQUIRED");
        assertCode(() -> results.approve(election.id(), new ApproveResult("KKW/23/2026", null, Set.of()),
            chair.getId()), RuleViolationException.class, "TERM_START_REQUIRED");

        ElectionResult approved = results.approve(election.id(),
            new ApproveResult("KKW/23/2026", LocalDate.now(), Set.of()), chair.getId());

        assertThat(approved.status()).isEqualTo(ResultStatus.APPROVED);
        assertThat(approved.approvalDecisionReference()).isEqualTo("KKW/23/2026");
        assertThat(elections.get(election.id()).state()).isEqualTo(ElectionState.RESULT_PUBLISHED);
        assertThat(bodyMembershipRepository.findActiveByBodyId(kkr.getId(), LocalDate.now()).stream()
                                           .map(m -> m.getMember().getId()))
            .contains(alpha.getId(), gamma.getId()).doesNotContain(beta.getId());
        assertThat(jdbc.queryForObject("SELECT valid_to FROM body_memberships WHERE id = ?", LocalDate.class,
            zkMandate.getId())).isEqualTo(LocalDate.now());
        assertThat(jdbc.queryForObject("SELECT decision_reference FROM body_membership_endings"
            + " WHERE body_membership_id = ?", String.class, zkMandate.getId())).isEqualTo("KKW/23/2026");
        assertThat(jdbc.queryForObject("SELECT reason FROM election_events WHERE election_id = ?"
            + " AND event_type = 'MANDATE_ENDED'", String.class, election.id())).isEqualTo("STATUTE_ART_18_1_6");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM mandate_parity_declarations WHERE source = 'CANDIDACY'",
            Integer.class)).isEqualTo(2);
        assertThat(eventTypes(election.id())).contains("RESULT_COMPUTED", "PROTOCOL_APPROVED", "RESULT_PUBLISHED",
            "MANDATES_GRANTED");
        assertCode(() -> results.approve(election.id(), new ApproveResult("KKW/24/2026", LocalDate.now(), Set.of()),
            chair.getId()), ConflictException.class, "RESULT_ALREADY_APPROVED");
        assertThatThrownBy(() -> jdbc.update("UPDATE election_results SET unfilled = 1"))
            .isInstanceOf(DataAccessException.class);
        assertThat(jdbc.queryForList("SELECT payload::text || coalesce(reason, '') FROM election_events"
            + " WHERE election_id = ?", String.class, election.id()).toString()).doesNotContain("Alfa");
        jdbc.update("TRUNCATE TABLE mandate_parity_declarations");
    }

    @Test
    void aTieWaitsForTheCommissionAndTheResolutionIsFinal() {
        TBody kkr = body("audit-commission");
        long type = memberType(BodyKind.AUDIT_COMMISSION, "MEMBER").getId();
        Map<TMember, ParityGroup> remaining = remainingOfKkr(kkr, ParityGroup.NON_FEMALE, ParityGroup.NON_FEMALE,
            ParityGroup.NON_FEMALE, ParityGroup.NON_FEMALE);
        Election election = supplementaryDraft(kkr, 1, type);
        declareAll(kkr, remaining);
        move(election.id(), ElectionState.NOMINATIONS_OPEN);

        TMember one = newMember("Jedna", "Kandydatka", "mazowieckie");
        TMember two = newMember("Druga", "Kandydatka", "mazowieckie");
        long question = elections.questions(election.id()).getFirst().id();
        Candidacy first = elections.submitCandidacy(election.id(), candidacy(question, one, ParityGroup.FEMALE),
            chair.getId());
        Candidacy second = elections.submitCandidacy(election.id(), candidacy(question, two, ParityGroup.FEMALE),
            chair.getId());

        for (Candidacy candidacy : List.of(first, second)) {
            elections.recordConsent(election.id(), candidacy.id(), candidacy.candidateMemberId());
        }

        move(election.id(), ElectionState.VERIFICATION);

        for (Candidacy candidacy : List.of(first, second)) {
            elections.verifyCandidacy(election.id(), candidacy.id(),
                new VerifyCandidacy(VerificationDecision.ACCEPTED, "KKW/22/2026", null), chair.getId());
        }

        move(election.id(), ElectionState.READY);
        jdbc.update("UPDATE elections SET state = 'VOTING_CLOSED' WHERE id = ?", election.id());

        TallyInput tally = new TallyInput(Map.of(first.id(), 30, second.id(), 30), null, null);
        ElectionResult pending = results.record(election.id(), tally, chair.getId());

        assertThat(pending.status()).isEqualTo(ResultStatus.TIE_PENDING);
        assertThat(pending.tied()).containsExactly(first.id(), second.id());
        assertThat(results.result(election.id())).isNull();
        assertThat(eventTypes(election.id())).contains("TIE_PENDING");

        assertCode(() -> results.resolveTie(election.id(), new ResolveTie(List.of(second.id(), first.id()), null, "los"),
            chair.getId()), DomainException.class, "DECISION_REFERENCE_REQUIRED");

        results.resolveTie(election.id(), new ResolveTie(List.of(second.id(), first.id()), "KKW/25/2026", "los"),
            chair.getId());

        assertCode(() -> results.resolveTie(election.id(), new ResolveTie(List.of(first.id(), second.id()), "KKW/26/2026",
            "inny los"), chair.getId()), ConflictException.class, "TIE_ALREADY_RESOLVED");

        ElectionResult resolved = results.record(election.id(), tally, chair.getId());

        assertThat(resolved.status()).isEqualTo(ResultStatus.COMPUTED);
        assertThat(resolved.entries().stream().filter(e -> e.outcome() == ResultOutcome.ELECTED)
                           .map(ResultEntry::candidacyId)).containsExactly(second.id());
        assertThatThrownBy(() -> jdbc.update("UPDATE election_tie_resolutions SET reason = 'x'"))
            .isInstanceOf(DataAccessException.class);
    }

    @Test
    void aTurnoutBelowTheMinimumBlocksTheApproval() {
        Election election = draft();
        elections.setParameters(election.id(), new SetParameters(board("mazowieckie").getId(), 3, 5, LocalDate.now(),
            false, null, 50, null, null), chair.getId());
        elections.setSchedule(election.id(), new ScheduleChange(schedule(), null, null), chair.getId());
        elections.setTrustees(election.id(), trusteeIds(), chair.getId());
        move(election.id(), ElectionState.NOMINATIONS_OPEN);

        long question = elections.questions(election.id()).getFirst().id();
        Candidacy only = elections.submitCandidacy(election.id(), candidacy(question, kandydat, ParityGroup.FEMALE),
            chair.getId());

        elections.recordConsent(election.id(), only.id(), kandydat.getId());
        move(election.id(), ElectionState.VERIFICATION);
        elections.verifyCandidacy(election.id(), only.id(),
            new VerifyCandidacy(VerificationDecision.ACCEPTED, "KKW/22/2026", null), chair.getId());
        move(election.id(), ElectionState.READY);
        jdbc.update("UPDATE elections SET state = 'VOTING_CLOSED' WHERE id = ?", election.id());

        ElectionResult computed = results.record(election.id(), new TallyInput(Map.of(only.id(), 3), null, 0),
            chair.getId());

        assertThat(computed.quorumMet()).isFalse();
        assertThat(computed.unfilled()).isEqualTo(2);
        assertCode(() -> results.approve(election.id(), new ApproveResult("KKW/23/2026", LocalDate.now(), Set.of()),
            chair.getId()), RuleViolationException.class, "TURNOUT_BELOW_MINIMUM");
    }

    @Test
    void anAcceptanceResultElectsWhoHasMoreForThanAgainstAndKeepsTheParityCapAndTheVacancies() {
        TBody kkr = body("audit-commission");
        long type = memberType(BodyKind.AUDIT_COMMISSION, "MEMBER").getId();
        Map<TMember, ParityGroup> remaining = remainingOfKkr(kkr, ParityGroup.NON_FEMALE, ParityGroup.NON_FEMALE,
            ParityGroup.FEMALE);
        Election election = supplementaryDraft(kkr, 2, type);
        declareAll(kkr, remaining);
        move(election.id(), ElectionState.NOMINATIONS_OPEN);

        TMember alpha = newMember("Alfa", "Pierwszy", "mazowieckie");
        TMember beta = newMember("Beta", "Drugi", "mazowieckie");
        TMember gamma = newMember("Gamma", "Trzecia", "mazowieckie");
        long question = elections.questions(election.id()).getFirst().id();

        Candidacy a = elections.submitCandidacy(election.id(), candidacy(question, alpha, ParityGroup.NON_FEMALE),
            chair.getId());
        Candidacy b = elections.submitCandidacy(election.id(), candidacy(question, beta, ParityGroup.NON_FEMALE),
            chair.getId());
        Candidacy g = elections.submitCandidacy(election.id(), candidacy(question, gamma, ParityGroup.FEMALE),
            chair.getId());

        for (Candidacy candidacy : List.of(a, b, g)) {
            elections.recordConsent(election.id(), candidacy.id(), candidacy.candidateMemberId());
        }

        move(election.id(), ElectionState.VERIFICATION);

        for (Candidacy candidacy : List.of(a, b, g)) {
            elections.verifyCandidacy(election.id(), candidacy.id(),
                new VerifyCandidacy(VerificationDecision.ACCEPTED, "KKW/22/2026", null), chair.getId());
        }

        move(election.id(), ElectionState.READY);
        jdbc.update("UPDATE elections SET state = 'VOTING_CLOSED', ballot_mode = 'ACCEPTANCE' WHERE id = ?",
            election.id());

        assertCode(() -> results.record(election.id(), new TallyInput(Map.of(), null, 9), chair.getId()),
            RuleViolationException.class, "BALLOT_MODE_MISMATCH");

        Map<Long, AcceptanceVotes> counts = Map.of(
            a.id(), new AcceptanceVotes(10, 2, 1),
            b.id(), new AcceptanceVotes(7, 1, 0),
            g.id(), new AcceptanceVotes(5, 5, 3));
        Map<Long, Integer> margins = Map.of(a.id(), 8, b.id(), 6, g.id(), 0);

        ElectionResult computed = results.record(election.id(), new TallyInput(margins, null, 13, counts),
            chair.getId());

        assertThat(computed.ballotMode()).isEqualTo(BallotMode.ACCEPTANCE);
        assertThat(computed.unfilled()).isEqualTo(1);
        assertThat(computed.entries().stream().filter(e -> e.outcome() == ResultOutcome.ELECTED)
                           .map(ResultEntry::candidacyId)).containsExactly(a.id());
        assertThat(computed.entries().stream().filter(e -> e.outcome() == ResultOutcome.SKIPPED_PARITY)
                           .map(ResultEntry::candidacyId)).containsExactly(b.id());
        assertThat(computed.entries().stream().filter(e -> e.outcome() == ResultOutcome.REJECTED_BY_VOTERS)
                           .map(ResultEntry::candidacyId)).containsExactly(g.id());

        ResultEntry first = computed.entries().getFirst();

        assertThat(first.votesFor()).isEqualTo(10);
        assertThat(first.votesAgainst()).isEqualTo(2);
        assertThat(first.votesAbstain()).isEqualTo(1);
        assertThat(eventTypes(election.id())).contains("RESULT_COMPUTED", "SEATS_UNFILLED");
        assertThat(jdbc.queryForObject("SELECT ballot_mode FROM election_results WHERE election_id = ?", String.class,
            election.id())).isEqualTo("ACCEPTANCE");
        assertThatThrownBy(() -> jdbc.update("UPDATE election_results SET ballot_mode = 'PLURALITY'"))
            .isInstanceOf(DataAccessException.class);
        jdbc.update("TRUNCATE TABLE mandate_parity_declarations");
    }
}
