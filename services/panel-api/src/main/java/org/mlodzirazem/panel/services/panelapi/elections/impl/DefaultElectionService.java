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
package org.mlodzirazem.panel.services.panelapi.elections.impl;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.bodies.AssignMembership;
import org.mlodzirazem.panel.services.panelapi.bodies.BodyMembershipService;
import org.mlodzirazem.panel.services.panelapi.bodies.FunctionViolation;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.core.error.InvalidInputException;
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.elections.BallotMode;
import org.mlodzirazem.panel.services.panelapi.elections.Candidacy;
import org.mlodzirazem.panel.services.panelapi.elections.CandidacyWarning;
import org.mlodzirazem.panel.services.panelapi.elections.Election;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionEvent;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionEventType;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionKind;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionQuestion;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionSchedule;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionService;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionState;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionParameters;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionPlanning;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionTransition;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionTrustee;
import org.mlodzirazem.panel.services.panelapi.elections.EligibilityPolicy;
import org.mlodzirazem.panel.services.panelapi.elections.EligibleVoter;
import org.mlodzirazem.panel.services.panelapi.elections.MandateParity;
import org.mlodzirazem.panel.services.panelapi.elections.NewCandidacy;
import org.mlodzirazem.panel.services.panelapi.elections.ParityGroup;
import org.mlodzirazem.panel.services.panelapi.elections.ParityOverview;
import org.mlodzirazem.panel.services.panelapi.elections.ParityRules;
import org.mlodzirazem.panel.services.panelapi.elections.RollPreview;
import org.mlodzirazem.panel.services.panelapi.elections.RollSummary;
import org.mlodzirazem.panel.services.panelapi.elections.SetParameters;
import org.mlodzirazem.panel.services.panelapi.elections.TieRule;
import org.mlodzirazem.panel.services.panelapi.elections.NewElection;
import org.mlodzirazem.panel.services.panelapi.elections.ScheduleChange;
import org.mlodzirazem.panel.services.panelapi.elections.TrusteeRole;
import org.mlodzirazem.panel.services.panelapi.elections.TrusteeRules;
import org.mlodzirazem.panel.services.panelapi.elections.UpdateElection;
import org.mlodzirazem.panel.services.panelapi.elections.VerificationDecision;
import org.mlodzirazem.panel.services.panelapi.elections.VerifyCandidacy;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembership;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembershipRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyTemplateMemberType;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyTemplateMemberTypeRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.MemberStatus;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMemberRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
class DefaultElectionService implements ElectionService {

    private static final Set<BodyKind> NATIONAL_ELECTED_KINDS = Set.of(BodyKind.NATIONAL_BOARD, BodyKind.PEER_COURT,
        BodyKind.AUDIT_COMMISSION, BodyKind.ELECTORAL_COMMISSION);

    private static final String SELECT_ELECTION = """
        SELECT id, title, kind, district_body_id, kkw_body_id, decision_reference, state,
               nominations_open_at, nominations_close_at, verification_deadline_at, voting_open_at,
               voting_close_at, results_announcement_at, campaign_end_at, trustee_threshold, belenios_uuid, election_fingerprint,
               created_at, target_body_id, seats_to_fill, seats_full, roll_date, blank_vote, tie_rule,
               min_turnout_percent, parameters_set_at, ballot_mode, nominations_on_announcement
        FROM elections
        """;

    private static final String SELECT_CANDIDACY = """
        SELECT c.id, c.election_id, c.question_id, c.candidate_member_id,
               m.preferred_name_first || ' ' || m.preferred_name_last AS candidate_name,
               c.submitted_by_member_id, c.submitted_at, c.consent_at, c.verification_decision,
               c.verification_decided_at, c.verification_decision_reference, c.verification_reason, c.parity_group, c.withdrawn_at, c.withdrawal_reason
        FROM election_candidacies c
                 JOIN members m ON m.id = c.candidate_member_id
        WHERE c.election_id = :election
        ORDER BY c.question_id, c.id
        """;

    private static final String SELECT_WARNINGS = """
        SELECT c.id AS candidacy_id, w.value ->> 'code' AS code,
               CAST(w.value ->> 'bodyId' AS BIGINT) AS body_id, b.name AS body_name
        FROM election_candidacies c
                 CROSS JOIN LATERAL jsonb_array_elements(c.warnings) AS w (value)
                 LEFT JOIN bodies b ON b.id = CAST(w.value ->> 'bodyId' AS BIGINT)
        WHERE c.election_id = :election
        ORDER BY c.id
        """;

    private final JdbcClient jdbc;
    private final TMemberRepository members;
    private final TBodyRepository bodies;
    private final TBodyTemplateMemberTypeRepository memberTypes;
    private final TBodyMembershipRepository memberships;
    private final BodyMembershipService bodyMemberships;
    private final EligibilityPolicy eligibility;
    private final ElectionEventLog eventLog;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public List<Election> list() {
        return jdbc.sql(SELECT_ELECTION + " ORDER BY id DESC").query(DefaultElectionService::mapElection).list();
    }

    @Override
    @Transactional(readOnly = true)
    public Election get(long electionId) {
        return load(electionId, false);
    }

    @Override
    @Transactional
    public Election createDraft(NewElection command, long actorMemberId) {
        String title = text(command.title(), "TITLE", 200);
        String reference = text(command.decisionReference(), "DECISION_REFERENCE", 200);
        TBody kkw = bodies.findById(command.kkwBodyId()).orElseThrow(() -> new NotFoundException("Body",
            command.kkwBodyId()));

        if (kindOf(kkw) != BodyKind.ELECTORAL_COMMISSION) {
            throw new RuleViolationException("KKW_BODY_INVALID", "The commission of an election must be a commission body");
        }

        Long districtBodyId = checkedDistrict(command.kind(), command.districtBodyId());

        long id = jdbc.sql("""
                   INSERT INTO elections (title, kind, district_body_id, kkw_body_id, decision_reference, created_by_id)
                   VALUES (:title, :kind, :district, :kkw, :reference, :actor)
                   RETURNING id
                   """)
                      .param("title", title)
                      .param("kind", command.kind().name())
                      .param("district", districtBodyId, Types.BIGINT)
                      .param("kkw", command.kkwBodyId())
                      .param("reference", reference)
                      .param("actor", actorMemberId)
                      .query(Long.class)
                      .single();

        logEvent(id, ElectionEventType.DRAFT_CREATED, actorMemberId,
            List.of("title", "kind", "districtBodyId", "kkwBodyId", "decisionReference"), Map.of(), null, null);

        return load(id, false);
    }

    @Override
    @Transactional
    public Election updateDraft(long electionId, UpdateElection command, long actorMemberId) {
        Election election = load(electionId, true);

        if (election.state() != ElectionState.DRAFT) {
            throw new ConflictException("ELECTION_NOT_DRAFT", "Only a draft election can be edited");
        }

        List<String> changed = new ArrayList<>();
        String title = election.title();
        String reference = election.decisionReference();
        Long district = election.districtBodyId();

        if (command.title() != null) {
            String value = text(command.title(), "TITLE", 200);

            if (!value.equals(title)) {
                title = value;
                changed.add("title");
            }
        }

        if (command.decisionReference() != null) {
            String value = text(command.decisionReference(), "DECISION_REFERENCE", 200);

            if (!value.equals(reference)) {
                reference = value;
                changed.add("decisionReference");
            }
        }

        if (command.clearDistrict() || command.districtBodyId() != null) {
            if (command.clearDistrict() && command.districtBodyId() != null) {
                throw new RuleViolationException("DISTRICT_INVALID", "Wybierz jeden zakres wyborów.");
            }
            Long value = checkedDistrict(election.kind(), command.clearDistrict() ? null : command.districtBodyId());
            if (!Objects.equals(value, district)) {
                if (election.parameters() != null || Boolean.TRUE.equals(jdbc.sql("SELECT EXISTS (SELECT 1 FROM kkw_requests WHERE election_id=:id)")
                    .param("id", electionId).query(Boolean.class).single())) {
                    throw new ConflictException("DISTRICT_LOCKED", "Zakres wyborów jest związany z parametrami lub zatwierdzonym wnioskiem. Utwórz nowy szkic.");
                }
                district = value;
                changed.add("districtBodyId");
            }
        }

        if (changed.isEmpty()) {
            return election;
        }

        jdbc.sql("UPDATE elections SET title = :title, decision_reference = :reference, district_body_id = :district,"
                + " updated_at = now() WHERE id = :id")
            .param("title", title)
            .param("reference", reference)
            .param("district", district, Types.BIGINT)
            .param("id", electionId)
            .update();

        logEvent(electionId, ElectionEventType.DRAFT_UPDATED, actorMemberId, changed, Map.of(), null, null);

        return load(electionId, false);
    }

    @Override
    @Transactional
    public Election setSchedule(long electionId, ScheduleChange command, long actorMemberId) {
        Election election = load(electionId, true);

        if (!election.state().allowsScheduleChanges()) {
            throw new ConflictException("ELECTION_SCHEDULE_LOCKED", "The schedule can no longer be changed");
        }

        ElectionSchedule schedule = command.schedule();
        schedule.validate();

        String reason = optionalText(command.reason(), "REASON", 500);
        String reference = optionalText(command.decisionReference(), "DECISION_REFERENCE", 200);
        ElectionSchedule old = election.schedule();
        List<String> changed = new ArrayList<>();

        addIfChanged(changed, "nominationsOpenAt", old.nominationsOpenAt(), schedule.nominationsOpenAt());
        addIfChanged(changed, "nominationsCloseAt", old.nominationsCloseAt(), schedule.nominationsCloseAt());
        addIfChanged(changed, "verificationDeadlineAt", old.verificationDeadlineAt(), schedule.verificationDeadlineAt());
        addIfChanged(changed, "votingOpenAt", old.votingOpenAt(), schedule.votingOpenAt());
        addIfChanged(changed, "votingCloseAt", old.votingCloseAt(), schedule.votingCloseAt());
        addIfChanged(changed, "resultsAnnouncementAt", old.resultsAnnouncementAt(), schedule.resultsAnnouncementAt());

        addIfChanged(changed, "campaignEndAt", old.campaignEndAt(), schedule.campaignEndAt());
        if (old.nominationsOnAnnouncement() != schedule.nominationsOnAnnouncement()) changed.add("nominationsOnAnnouncement");
        if (election.state() != ElectionState.DRAFT && (old.nominationsOnAnnouncement() != schedule.nominationsOnAnnouncement()
            || (old.nominationsOnAnnouncement() && !Objects.equals(old.nominationsOpenAt(), schedule.nominationsOpenAt()))))
            throw new ConflictException("NOMINATIONS_MODE_LOCKED", "Nie można zmienić trybu otwarcia po ogłoszeniu wyborów.");

        if (changed.isEmpty()) {
            return election;
        }

        if (election.state() != ElectionState.DRAFT && (reason == null || reference == null)) {
            throw new RuleViolationException("CHANGE_REASON_REQUIRED",
                "A schedule correction needs a reason and a decision reference");
        }

        JdbcClient.StatementSpec update = jdbc.sql("""
            UPDATE elections
            SET nominations_open_at = CAST(:nominationsOpenAt AS TIMESTAMPTZ),
                nominations_close_at = CAST(:nominationsCloseAt AS TIMESTAMPTZ),
                verification_deadline_at = CAST(:verificationDeadlineAt AS TIMESTAMPTZ),
                voting_open_at = CAST(:votingOpenAt AS TIMESTAMPTZ),
                voting_close_at = CAST(:votingCloseAt AS TIMESTAMPTZ),
                results_announcement_at = CAST(:resultsAnnouncementAt AS TIMESTAMPTZ),
                campaign_end_at = CAST(:campaignEndAt AS TIMESTAMPTZ),
                nominations_on_announcement = :onAnnouncement,
                updated_at = now()
            WHERE id = :id
            """).param("id", electionId);
        update = ts(update, "nominationsOpenAt", schedule.nominationsOpenAt()).param("onAnnouncement", schedule.nominationsOnAnnouncement());
        update = ts(update, "nominationsCloseAt", schedule.nominationsCloseAt());
        update = ts(update, "verificationDeadlineAt", schedule.verificationDeadlineAt());
        update = ts(update, "votingOpenAt", schedule.votingOpenAt());
        update = ts(update, "votingCloseAt", schedule.votingCloseAt());
        update = ts(update, "resultsAnnouncementAt", schedule.resultsAnnouncementAt());
        update = ts(update, "campaignEndAt", schedule.campaignEndAt());
        update.update();

        logEvent(electionId, ElectionEventType.SCHEDULE_SET, actorMemberId, changed, Map.of(), reason, reference);

        if (ElectionPlanning.announcementLate(schedule)) {
            logEvent(electionId, ElectionEventType.SCHEDULE_WARNING, actorMemberId, List.of("resultsAnnouncementAt"),
                Map.of(), null, null);
        }

        return load(electionId, false);
    }

    @Override
    @Transactional
    public List<ElectionTrustee> setTrustees(long electionId, List<Long> memberIds, long actorMemberId) {
        Election election = load(electionId, true);

        if (!election.state().allowsTrusteeChanges()) {
            throw new ConflictException("ELECTION_TRUSTEES_LOCKED", "The trustees can no longer be changed");
        }

        LocalDate today = LocalDate.now(clock);
        Map<Long, TBodyMembership> commission = new HashMap<>();

        for (TBodyMembership membership : memberships.findActiveByBodyId(election.kkwBodyId(), today)) {
            commission.putIfAbsent(membership.getMember().getId(), membership);
        }

        Set<Long> candidates = candidateMemberIds(electionId);
        List<TrusteeRules.Candidate> checked = new ArrayList<>();

        for (Long memberId : memberIds) {
            TBodyMembership seat = commission.get(memberId);

            if (seat == null) {
                throw new RuleViolationException("TRUSTEE_NOT_COMMISSION_MEMBER",
                    "A trustee must be an active member of the commission of the election");
            }

            boolean chair = "CHAIR".equals(seat.getMemberType().getCode());

            checked.add(new TrusteeRules.Candidate(memberId, chair, holdsItProxyMandate(memberId),
                candidates.contains(memberId)));
        }

        TrusteeRules.validate(checked);

        jdbc.sql("DELETE FROM election_trustees WHERE election_id = :id").param("id", electionId).update();

        for (Long memberId : memberIds) {
            insertTrustee(electionId, memberId, TrusteeRole.TRUSTEE, actorMemberId);
        }

        setThreshold(electionId, TrusteeRules.THRESHOLD);

        logEvent(electionId, ElectionEventType.TRUSTEES_SET, actorMemberId, List.of("trustees"), Map.of(), null, null);

        return trustees(electionId);
    }

    @Override
    @Transactional
    public Election transition(long electionId, ElectionTransition command, long actorMemberId) {
        Election election = load(electionId, true);
        ElectionState target = command.target();

        if (!ElectionState.manual().contains(target)) {
            throw new RuleViolationException("TRANSITION_NOT_AVAILABLE", "This transition is not available");
        }

        if (!election.state().canMoveTo(target)) {
            throw new ConflictException("ELECTION_TRANSITION_INVALID",
                "The election cannot move from " + election.state() + " to " + target);
        }

        String reason = optionalText(command.reason(), "REASON", 500);
        String reference = optionalText(command.decisionReference(), "DECISION_REFERENCE", 200);

        switch (target) {
            case NOMINATIONS_OPEN -> {
                ElectionSchedule s = election.schedule();
                if (s.nominationsOnAnnouncement()) {
                    var announced = ElectionSchedule.simplified(clock.instant(), s.nominationsCloseAt(), s.campaignEndAt(), s.votingOpenAt(), s.votingCloseAt(), true);
                    election = setSchedule(electionId, new ScheduleChange(announced, null, null), actorMemberId);
                }
                requireReadyToOpenNominations(election);
            }
            case READY -> {
                requireAllCandidaciesDecided(electionId);
                requireRollFrozen(election);
            }
            case CANCELLED -> {
                if (reason == null || reference == null) {
                    throw new RuleViolationException("CHANGE_REASON_REQUIRED",
                        "Cancelling an election needs a reason and a decision reference");
                }
            }
            default -> {
            }
        }

        ParityRules.RemainingAssessment remaining = target == ElectionState.NOMINATIONS_OPEN
            ? supplementaryAssessment(election) : null;

        jdbc.sql("UPDATE elections SET state = :state, updated_at = now() WHERE id = :id")
            .param("state", target.name())
            .param("id", electionId)
            .update();

        ElectionEventType type = switch (target) {
            case NOMINATIONS_OPEN -> ElectionEventType.NOMINATIONS_OPENED;
            case VERIFICATION -> ElectionEventType.VERIFICATION_STARTED;
            case READY -> ElectionEventType.MARKED_READY;
            default -> ElectionEventType.CANCELLED;
        };

        logEvent(electionId, type, actorMemberId, List.of("state"), Map.of(), reason, reference);

        if (remaining != null && remaining.unreachable()) {
            logEvent(electionId, ElectionEventType.PARITY_UNREACHABLE, actorMemberId, List.of("parity"), Map.of(),
                null, null);
        }

        return load(electionId, false);
    }

    @Override
    @Transactional
    public Candidacy submitCandidacy(long electionId, NewCandidacy command, long actorMemberId) {
        Election election = load(electionId, true);

        if (election.state() != ElectionState.NOMINATIONS_OPEN) {
            throw new ConflictException("ELECTION_NOT_ACCEPTING_NOMINATIONS", "Nominations are not open");
        }

        Instant close = election.schedule().nominationsCloseAt();

        if (close != null && !Instant.now(clock).isBefore(close)) {
            throw new ConflictException("NOMINATIONS_CLOSED", "The nomination period has ended");
        }

        if (command.parityGroup() == null) {
            throw new RuleViolationException("PARITY_DECLARATION_REQUIRED",
                "A candidacy must declare the parity group of the candidate");
        }

        ElectionQuestion question = questions(electionId).stream()
                                                         .filter(q -> q.id() == command.questionId())
                                                         .findFirst()
                                                         .orElseThrow(() -> new NotFoundException("Question",
                                                             command.questionId()));
        TMember candidate = members.findById(command.candidateMemberId())
                                   .orElseThrow(() -> new NotFoundException("Member", command.candidateMemberId()));

        if (candidate.getStatus() == MemberStatus.REMOVED || candidate.getStatus() == MemberStatus.FORM_REQUEST) {
            throw new RuleViolationException("CANDIDATE_NOT_ELIGIBLE", "This member cannot stand as a candidate");
        }

        Integer existing = jdbc.sql("SELECT COUNT(*) FROM election_candidacies WHERE question_id = :question"
                + " AND candidate_member_id = :member")
                               .param("question", question.id())
                               .param("member", candidate.getId())
                               .query(Integer.class)
                               .single();

        if (existing > 0) {
            throw new ConflictException("CANDIDACY_EXISTS", "The member is already a candidate in this question");
        }

        List<CandidacyWarning> warnings = warningsFor(election, question, candidate.getId());

        long id = jdbc.sql("""
                   INSERT INTO election_candidacies (election_id, question_id, candidate_member_id,
                                                     submitted_by_member_id, warnings, parity_group)
                   VALUES (:election, :question, :candidate, :submitter, CAST(:warnings AS JSONB), :parity)
                   RETURNING id
                   """)
                      .param("election", electionId)
                      .param("question", question.id())
                      .param("candidate", candidate.getId())
                      .param("submitter", actorMemberId)
                      .param("warnings", warningsJson(warnings))
                      .param("parity", command.parityGroup().name())
                      .query(Long.class)
                      .single();

        logEvent(electionId, ElectionEventType.CANDIDACY_SUBMITTED, actorMemberId, List.of("candidacy"),
            Map.of("candidacyId", id), null, null);

        if (candidate.getId() == actorMemberId) {
            jdbc.sql("UPDATE election_candidacies SET consent_at = now() WHERE id = :id")
                .param("id", id)
                .update();

            logEvent(electionId, ElectionEventType.CANDIDACY_CONSENTED, actorMemberId, List.of("consentAt"),
                Map.of("candidacyId", id), null, null);
        }

        excludeFromTrustees(election, candidate.getId(), actorMemberId);

        return candidacy(electionId, id);
    }

    @Override
    @Transactional
    public Candidacy recordConsent(long electionId, long candidacyId, long actorMemberId) {
        Election election = load(electionId, true);
        Candidacy candidacy = candidacy(electionId, candidacyId);

        if (candidacy.withdrawnAt() != null) throw new ConflictException("CANDIDACY_WITHDRAWN", "Kandydatura została wycofana.");
        if (candidacy.candidateMemberId() != actorMemberId) {
            throw new ForbiddenException("Only the candidate can give the consent");
        }

        if (election.state() != ElectionState.NOMINATIONS_OPEN && election.state() != ElectionState.VERIFICATION) {
            throw new ConflictException("ELECTION_NOT_ACCEPTING_NOMINATIONS", "Nominations are not open");
        }

        if (candidacy.consentAt() != null) {
            throw new ConflictException("CONSENT_ALREADY_RECORDED", "The consent has already been given");
        }

        jdbc.sql("UPDATE election_candidacies SET consent_at = now() WHERE id = :id AND consent_at IS NULL")
            .param("id", candidacyId)
            .update();

        logEvent(electionId, ElectionEventType.CANDIDACY_CONSENTED, actorMemberId, List.of("consentAt"),
            Map.of("candidacyId", candidacyId), null, null);

        return candidacy(electionId, candidacyId);
    }

    @Override
    @Transactional
    public Candidacy verifyCandidacy(long electionId, long candidacyId, VerifyCandidacy command, long actorMemberId) {
        Election election = load(electionId, true);
        Candidacy candidacy = candidacy(electionId, candidacyId);

        if (candidacy.withdrawnAt() != null) throw new ConflictException("CANDIDACY_WITHDRAWN", "Kandydatura została wycofana.");
        if (candidacy.candidateMemberId() == actorMemberId) {
            throw new ForbiddenException("Nie można rozpatrywać własnej kandydatury");
        }

        if (election.state() != ElectionState.VERIFICATION) {
            throw new ConflictException("ELECTION_NOT_IN_VERIFICATION", "The election is not in the verification stage");
        }

        if (candidacy.decision() != null) {
            throw new ConflictException("CANDIDACY_ALREADY_DECIDED", "The decision of the commission is final");
        }

        VerificationDecision decision = command.decision();

        if (decision == null) {
            throw new InvalidInputException("DECISION_REQUIRED", "The decision is required");
        }

        String reference = text(command.decisionReference(), "DECISION_REFERENCE", 200);
        String reason = optionalText(command.reason(), "REASON", 500);

        if (decision == VerificationDecision.REJECTED && reason == null) {
            throw new RuleViolationException("REASON_REQUIRED", "A rejection needs a reason");
        }

        if (decision == VerificationDecision.ACCEPTED) {
            if (candidacy.consentAt() == null) {
                throw new RuleViolationException("CANDIDATE_CONSENT_MISSING", "The candidate has not given the consent");
            }
        }

        int updated = jdbc.sql("""
                           UPDATE election_candidacies
                           SET verification_decision = :decision, verification_decided_at = now(),
                               verification_decided_by_member_id = :actor,
                               verification_decision_reference = :reference, verification_reason = :reason
                           WHERE id = :id AND verification_decision IS NULL
                           """)
                          .param("decision", decision.name())
                          .param("actor", actorMemberId)
                          .param("reference", reference)
                          .param("reason", reason, Types.VARCHAR)
                          .param("id", candidacyId)
                          .update();

        if (updated != 1) {
            throw new ConflictException("CANDIDACY_ALREADY_DECIDED", "The decision of the commission is final");
        }

        logEvent(electionId, ElectionEventType.CANDIDACY_VERIFIED, actorMemberId, List.of("verification"),
            Map.of("candidacyId", candidacyId), reason, reference);

        return candidacy(electionId, candidacyId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ElectionQuestion> questions(long electionId) {
        return jdbc.sql("""
                   SELECT q.id, q.ordinal, q.title, q.body_id, b.name AS body_name, q.member_type_id, q.seats,
                          q.min_choices, q.max_choices
                   FROM election_questions q
                            LEFT JOIN bodies b ON b.id = q.body_id
                   WHERE q.election_id = :id
                   ORDER BY q.ordinal
                   """)
                   .param("id", electionId)
                   .query((rs, n) -> new ElectionQuestion(
                       rs.getLong("id"),
                       rs.getInt("ordinal"),
                       rs.getString("title"),
                       rs.getObject("body_id", Long.class),
                       rs.getString("body_name"),
                       rs.getObject("member_type_id", Long.class),
                       rs.getInt("seats"),
                       rs.getInt("min_choices"),
                       rs.getInt("max_choices")))
                   .list();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ElectionTrustee> trustees(long electionId) {
        return jdbc.sql("""
                   SELECT t.member_id, m.preferred_name_first || ' ' || m.preferred_name_last AS member_name, t.role
                   FROM election_trustees t
                            JOIN members m ON m.id = t.member_id
                   WHERE t.election_id = :id
                   ORDER BY t.role DESC, t.id
                   """)
                   .param("id", electionId)
                   .query((rs, n) -> new ElectionTrustee(
                       rs.getLong("member_id"),
                       rs.getString("member_name"),
                       TrusteeRole.valueOf(rs.getString("role"))))
                   .list();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Candidacy> candidacies(long electionId) {
        Map<Long, List<CandidacyWarning>> warnings = new HashMap<>();

        jdbc.sql(SELECT_WARNINGS)
            .param("election", electionId)
            .query((rs, n) -> {
                warnings.computeIfAbsent(rs.getLong("candidacy_id"), k -> new ArrayList<>())
                        .add(new CandidacyWarning(rs.getString("code"), rs.getObject("body_id", Long.class),
                            rs.getString("body_name")));
                return rs.getLong("candidacy_id");
            })
            .list();

        return jdbc.sql(SELECT_CANDIDACY)
                   .param("election", electionId)
                   .query((rs, n) -> mapCandidacy(rs, warnings.getOrDefault(rs.getLong("id"), List.of())))
                   .list();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ElectionEvent> events(long electionId) {
        return jdbc.sql("""
                   SELECT e.id, e.event_type, e.actor_member_id, e.reason, e.decision_reference, e.created_at,
                          (SELECT m.preferred_name_first || ' ' || m.preferred_name_last
                           FROM members m WHERE m.id = e.actor_member_id) AS actor_name,
                          COALESCE((SELECT array_agg(f) FROM jsonb_array_elements_text(e.payload -> 'fields') AS f),
                                   CAST('{}' AS TEXT[])) AS fields
                   FROM election_events e
                   WHERE e.election_id = :id
                   ORDER BY e.id
                   """)
                   .param("id", electionId)
                   .query((rs, n) -> new ElectionEvent(
                       rs.getLong("id"),
                       rs.getString("event_type"),
                       rs.getObject("actor_member_id", Long.class),
                       rs.getString("actor_name"),
                       List.of((String[]) rs.getArray("fields").getArray()),
                       rs.getString("reason"),
                       rs.getString("decision_reference"),
                       instant(rs, "created_at")))
                   .list();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isVoter(long electionId, long memberId) {
        Election election = load(electionId, false);

        if (roll(electionId) != null) {
            return jdbc.sql("""
                       SELECT COUNT(*) FROM election_roll_entries r
                       JOIN election_roll_snapshots s ON s.id = r.snapshot_id
                       WHERE s.election_id = :election AND r.member_id = :member
                       """)
                       .param("election", electionId)
                       .param("member", memberId)
                       .query(Long.class)
                       .single() > 0;
        }

        return eligibility.isEligible(election, memberId, LocalDate.now(clock));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Long> electorate(long electionId) {
        Election election = load(electionId, false);

        if (roll(electionId) != null) {
            return jdbc.sql("""
                       SELECT r.member_id FROM election_roll_entries r
                       JOIN election_roll_snapshots s ON s.id = r.snapshot_id
                       WHERE s.election_id = :election
                       ORDER BY r.member_id
                       """)
                       .param("election", electionId)
                       .query(Long.class)
                       .list();
        }

        return eligibility.eligibleVoters(election, LocalDate.now(clock)).stream()
                          .map(EligibleVoter::memberId)
                          .sorted()
                          .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isCommissionMember(long electionId, long memberId) {
        return isCommissionMember(load(electionId, false), memberId);
    }

    private boolean isCommissionMember(Election election, long memberId) {
        boolean seated = memberships.findActiveByBodyId(election.kkwBodyId(), LocalDate.now(clock))
                                    .stream()
                                    .anyMatch(m -> m.getMember().getId() == memberId);

        if (seated) {
            return true;
        }

        Integer trustee = jdbc.sql("SELECT COUNT(*) FROM election_trustees WHERE election_id = :election"
                + " AND member_id = :member")
                              .param("election", election.id())
                              .param("member", memberId)
                              .query(Integer.class)
                              .single();

        return trustee > 0;
    }

    @Override
    @Transactional
    public Election setParameters(long electionId, SetParameters command, long actorMemberId) {
        Election election = load(electionId, true);

        if (!election.state().allowsScheduleChanges()) {
            throw new ConflictException("ELECTION_PARAMETERS_LOCKED", "The parameters can no longer be changed");
        }

        ElectionParameters old = election.parameters();
        boolean correction = election.state() != ElectionState.DRAFT;
        String reason = optionalText(command.reason(), "REASON", 500);
        String reference = optionalText(command.decisionReference(), "DECISION_REFERENCE", 200);

        if (correction && (reason == null || reference == null)) {
            throw new RuleViolationException("CHANGE_REASON_REQUIRED",
                "A correction of the parameters needs a reason and a decision reference");
        }

        if (reference == null) {
            reference = election.decisionReference();
        }

        if (command.targetBodyId() == null) {
            throw new RuleViolationException("TARGET_BODY_REQUIRED", "The organ filled by the election is required");
        }

        long targetId = command.targetBodyId();
        Integer mismatch = jdbc.sql("SELECT COUNT(*) FROM kkw_requests WHERE election_id=:id AND (target_id<>:target OR seats IS DISTINCT FROM :seats)")
            .param("id", electionId).param("target", targetId).param("seats", command.seatsToFill(), Types.INTEGER).query(Integer.class).single();
        if (mismatch != null && mismatch > 0) throw new RuleViolationException("KKW_REQUEST_PARAMETERS_MISMATCH", "Organ i liczba mandatów muszą odpowiadać zatwierdzonemu wnioskowi.");
        TBody target = bodies.findById(targetId).orElseThrow(() -> new NotFoundException("Body", targetId));
        BodyKind kind = kindOf(target);

        if (kind == null) {
            throw new RuleViolationException("TARGET_BODY_INVALID", "The target must be an organ");
        }

        requireElectedOrgan(election, target, kind);

        Integer seatsFull = ParityRules.fullSeats(kind).orElse(command.seatsFull());

        if (ParityRules.fullSeats(kind).isPresent() && command.seatsFull() != null
            && !command.seatsFull().equals(seatsFull)) {
            throw new RuleViolationException("SEATS_FULL_MISMATCH", "The full size of this organ is fixed by the statute");
        }

        if (seatsFull == null) {
            throw new RuleViolationException("SEATS_FULL_REQUIRED", "The full number of seats of the organ is required");
        }

        Integer seatsToFill = command.seatsToFill();

        if (old != null && election.state() != ElectionState.DRAFT
            && (old.targetBodyId() != targetId || !Objects.equals(old.seatsToFill(), seatsToFill))) {
            throw new ConflictException("ELECTION_NOT_DRAFT",
                "The organ and the number of seats are fixed once the election leaves draft");
        }

        if (seatsFull < 1 || seatsFull > 1000 || seatsToFill == null || seatsToFill < 1 || seatsToFill > seatsFull) {
            throw new RuleViolationException("SEATS_INVALID", "The number of seats is inconsistent");
        }

        LocalDate today = LocalDate.now(clock);
        List<TBodyMembership> seated = memberships.findActiveByBodyId(targetId, today);

        if (election.kind() == ElectionKind.SUPPLEMENTARY) {
            long remaining = seated.stream().map(m -> m.getMember().getId()).distinct().count();

            if (seatsToFill > seatsFull - remaining) {
                throw new RuleViolationException("SEATS_EXCEED_VACANCIES",
                    "A supplementary election fills the vacancies only");
            }
        }

        if (command.rollDate() == null) {
            throw new RuleViolationException("ROLL_DATE_REQUIRED", "The roll date is required");
        }

        if (command.blankVote() == null) {
            throw new RuleViolationException("BLANK_VOTE_REQUIRED", "It must be decided whether a blank vote is allowed");
        }

        Integer turnout = command.minTurnoutPercent();

        if (turnout != null && (turnout < 1 || turnout > 100)) {
            throw new RuleViolationException("TURNOUT_INVALID", "The minimum turnout is between 1 and 100 percent");
        }

        if (old == null) {
            ElectionPlanning.requireTimelyOrder(election.kind(), termEnd(seated), today);
        }

        TieRule tieRule = command.tieRule() == null ? TieRule.KKW_DECISION : command.tieRule();
        List<String> changed = new ArrayList<>();

        addIfDiffers(changed, "targetBodyId", old == null ? null : old.targetBodyId(), targetId);
        addIfDiffers(changed, "seatsToFill", old == null ? null : old.seatsToFill(), seatsToFill);
        addIfDiffers(changed, "seatsFull", old == null ? null : old.seatsFull(), seatsFull);
        addIfDiffers(changed, "rollDate", old == null ? null : old.rollDate(), command.rollDate());
        addIfDiffers(changed, "blankVote", old == null ? null : old.blankVote(), command.blankVote());
        addIfDiffers(changed, "tieRule", old == null ? null : old.tieRule(), tieRule);
        addIfDiffers(changed, "minTurnoutPercent", old == null ? null : old.minTurnoutPercent(), turnout);

        if (changed.isEmpty()) {
            return election;
        }

        jdbc.sql("""
            UPDATE elections
            SET target_body_id = :target, seats_to_fill = :toFill, seats_full = :full, roll_date = :rollDate,
                blank_vote = :blank, tie_rule = :tie, min_turnout_percent = :turnout, parameters_set_at = now(),
                updated_at = now()
            WHERE id = :id
            """)
            .param("target", targetId)
            .param("toFill", seatsToFill)
            .param("full", seatsFull)
            .param("rollDate", command.rollDate())
            .param("blank", command.blankVote())
            .param("tie", tieRule.name())
            .param("turnout", turnout, Types.INTEGER)
            .param("id", electionId)
            .update();

        if (election.state() == ElectionState.DRAFT
            && (changed.contains("targetBodyId") || changed.contains("seatsToFill") || questions(electionId).isEmpty())) {
            replaceQuestion(electionId, target, seatsToFill, actorMemberId);
        }

        jdbc.sql("""
            INSERT INTO election_parameter_revisions (election_id, target_body_id, seats_to_fill, seats_full, roll_date,
                                                      blank_vote, tie_rule, min_turnout_percent, decision_reference,
                                                      reason, set_by_id)
            VALUES (:id, :target, :toFill, :full, :rollDate, :blank, :tie, :turnout, :reference, :reason, :actor)
            """)
            .param("id", electionId)
            .param("target", targetId)
            .param("toFill", seatsToFill)
            .param("full", seatsFull)
            .param("rollDate", command.rollDate())
            .param("blank", command.blankVote())
            .param("tie", tieRule.name())
            .param("turnout", turnout, Types.INTEGER)
            .param("reference", reference)
            .param("reason", reason, Types.VARCHAR)
            .param("actor", actorMemberId)
            .update();

        logEvent(electionId, old == null ? ElectionEventType.PARAMETERS_SET : ElectionEventType.PARAMETERS_CORRECTED,
            actorMemberId, changed, Map.of(), reason, reference);

        return load(electionId, false);
    }

    @Override
    @Transactional
    public RollSummary freezeRoll(long electionId, String decisionReference, long actorMemberId) {
        Election election = load(electionId, true);
        ElectionParameters parameters = election.parameters();

        if (parameters == null) {
            throw new RuleViolationException("PARAMETERS_MISSING", "The parameters of the election are not set");
        }

        if (election.state() != ElectionState.NOMINATIONS_OPEN && election.state() != ElectionState.VERIFICATION
            && election.state() != ElectionState.READY) {
            throw new ConflictException("ROLL_NOT_AVAILABLE", "The roll cannot be frozen in this state");
        }

        String reference = text(decisionReference, "DECISION_REFERENCE", 200);

        if (roll(electionId) != null) {
            throw new ConflictException("ROLL_ALREADY_FROZEN", "The roll of this election is already frozen");
        }

        List<EligibleVoter> voters = eligibility.eligibleVoters(election, parameters.rollDate());
        Set<String> logins = new HashSet<>();
        List<EligibleVoter> entries = new ArrayList<>();

        for (EligibleVoter voter : voters) {
            if (voter.login() == null) {
                throw new RuleViolationException("ROLL_ADDRESS_MISSING",
                    "Every eligible voter needs a domain address before the roll can be frozen");
            }

            if (logins.add(voter.login())) {
                entries.add(voter);
            }
        }

        long snapshot = jdbc.sql("""
                            INSERT INTO election_roll_snapshots (election_id, policy_code, decision_reference,
                                                                 entries_count, frozen_by_id)
                            VALUES (:election, :policy, :reference, :count, :actor)
                            RETURNING id
                            """)
                            .param("election", electionId)
                            .param("policy", eligibility.code())
                            .param("reference", reference)
                            .param("count", entries.size())
                            .param("actor", actorMemberId)
                            .query(Long.class)
                            .single();

        for (EligibleVoter voter : entries) {
            jdbc.sql("INSERT INTO election_roll_entries (snapshot_id, member_id, login, district_id)"
                    + " VALUES (:snapshot, :member, :login, :district)")
                .param("snapshot", snapshot)
                .param("member", voter.memberId())
                .param("login", voter.login())
                .param("district", voter.districtId(), Types.BIGINT)
                .update();
        }

        logEvent(electionId, ElectionEventType.ROLL_FROZEN, actorMemberId, List.of("roll"),
            Map.of("entries", (long) entries.size()), null, reference);

        return roll(electionId);
    }

    @Override
    @Transactional(readOnly = true)
    public RollPreview rollPreview(long electionId) {
        return eligibility.preview(load(electionId, false));
    }

    @Override
    @Transactional(readOnly = true)
    public @Nullable RollSummary roll(long electionId) {
        return jdbc.sql("""
                   SELECT policy_code, decision_reference, entries_count, frozen_at
                   FROM election_roll_snapshots
                   WHERE election_id = :id
                   """)
                   .param("id", electionId)
                   .query((rs, n) -> new RollSummary(rs.getString("policy_code"), rs.getString("decision_reference"),
                       rs.getInt("entries_count"), instant(rs, "frozen_at")))
                   .optional()
                   .orElse(null);
    }

    @Override
    @Transactional
    public List<ElectionTrustee> appointTrustees(long electionId, long actorMemberId) {
        Election election = load(electionId, true);

        if (!election.state().allowsTrusteeChanges()) {
            throw new ConflictException("ELECTION_TRUSTEES_LOCKED", "The trustees can no longer be changed");
        }

        rewriteTrustees(election, actorMemberId, ElectionEventType.TRUSTEES_APPOINTED);

        return trustees(electionId);
    }

    @Override
    @Transactional(readOnly = true)
    public ParityOverview parityOverview(long electionId) {
        Election election = load(electionId, false);
        ElectionParameters parameters = election.parameters();

        if (parameters == null) {
            throw new RuleViolationException("PARAMETERS_MISSING", "The parameters of the election are not set");
        }

        int female = 0;
        int nonFemale = 0;
        List<Long> missing = new ArrayList<>();

        for (Map.Entry<Long, ParityGroup> entry : remainingDeclarations(election).entrySet()) {
            if (entry.getValue() == null) {
                missing.add(entry.getKey());
            } else if (entry.getValue() == ParityGroup.FEMALE) {
                female++;
            } else {
                nonFemale++;
            }
        }

        int cap = ParityRules.cap(parameters.seatsFull());

        return new ParityOverview(parameters.seatsFull(), cap, female, nonFemale, List.copyOf(missing),
            female > cap || nonFemale > cap);
    }

    @Override
    @Transactional
    public MandateParity declareMandateParity(
        long membershipId,
        ParityGroup group,
        String decisionReference,
        @Nullable String reason,
        long actorMemberId
    ) {
        TBodyMembership membership = memberships.findById(membershipId)
                                                .orElseThrow(() -> new NotFoundException("Body membership",
                                                    membershipId));

        if (membership.isVoided()) {
            throw new ConflictException("MEMBERSHIP_VOIDED", "A voided mandate has no parity group");
        }

        String reference = text(decisionReference, "DECISION_REFERENCE", 200);
        String note = optionalText(reason, "REASON", 500);
        ParityGroup previous = jdbc.sql("SELECT parity_group FROM mandate_parity_declarations"
                + " WHERE body_membership_id = :id ORDER BY id DESC LIMIT 1")
                                   .param("id", membershipId)
                                   .query(String.class)
                                   .optional()
                                   .map(ParityGroup::valueOf)
                                   .orElse(null);

        if (previous == group) {
            throw new ConflictException("PARITY_ALREADY_DECLARED", "The mandate already has this parity group");
        }

        if (previous != null && note == null) {
            throw new RuleViolationException("CHANGE_REASON_REQUIRED", "A correction of the parity group needs a reason");
        }

        jdbc.sql("""
            INSERT INTO mandate_parity_declarations (body_membership_id, parity_group, source, decision_reference,
                                                     reason, declared_by_id)
            VALUES (:membership, :group, 'KKW_ENTRY', :reference, :reason, :actor)
            """)
            .param("membership", membershipId)
            .param("group", group.name())
            .param("reference", reference)
            .param("reason", note, Types.VARCHAR)
            .param("actor", actorMemberId)
            .update();

        return mandateParities(membership.getBody().getId()).stream()
                                                           .filter(p -> p.membershipId() == membershipId)
                                                           .findFirst()
                                                           .orElseThrow();
    }

    @Override
    @Transactional(readOnly = true)
    public List<MandateParity> mandateParities(long bodyId) {
        return jdbc.sql("""
                   SELECT DISTINCT ON (d.body_membership_id) d.body_membership_id, bm.member_id, d.parity_group,
                          d.source, d.candidacy_id, d.decision_reference, d.reason, d.created_at
                   FROM mandate_parity_declarations d
                            JOIN body_memberships bm ON bm.id = d.body_membership_id
                   WHERE bm.body_id = :body
                   ORDER BY d.body_membership_id, d.id DESC
                   """)
                   .param("body", bodyId)
                   .query((rs, n) -> new MandateParity(
                       rs.getLong("body_membership_id"),
                       rs.getLong("member_id"),
                       ParityGroup.valueOf(rs.getString("parity_group")),
                       rs.getString("source"),
                       rs.getObject("candidacy_id", Long.class),
                       rs.getString("decision_reference"),
                       rs.getString("reason"),
                       instant(rs, "created_at")))
                   .list();
    }

    private Map<Long, ParityGroup> remainingDeclarations(Election election) {
        ElectionParameters parameters = election.parameters();
        Map<Long, ParityGroup> remaining = new LinkedHashMap<>();

        if (parameters == null || election.kind() != ElectionKind.SUPPLEMENTARY) {
            return remaining;
        }

        for (TBodyMembership membership : memberships.findActiveByBodyId(parameters.targetBodyId(),
            LocalDate.now(clock))) {
            long memberId = membership.getMember().getId();

            if (remaining.get(memberId) != null) {
                continue;
            }

            remaining.put(memberId, jdbc.sql("""
                SELECT d.parity_group
                FROM mandate_parity_declarations d
                         JOIN body_memberships bm ON bm.id = d.body_membership_id
                WHERE bm.body_id = :body AND bm.member_id = :member
                ORDER BY d.id DESC
                LIMIT 1
                """)
                                        .param("body", parameters.targetBodyId())
                                        .param("member", memberId)
                                        .query(String.class)
                                        .optional()
                                        .map(ParityGroup::valueOf)
                                        .orElse(null));
        }

        return remaining;
    }

    private ParityRules.@Nullable RemainingAssessment supplementaryAssessment(Election election) {
        ElectionParameters parameters = election.parameters();

        if (parameters == null || election.kind() != ElectionKind.SUPPLEMENTARY) {
            return null;
        }

        return ParityRules.assessRemaining(parameters.seatsFull(), new ArrayList<>(remainingDeclarations(election).values()));
    }

    private void requireRollFrozen(Election election) {
        if (election.parameters() != null && roll(election.id()) == null) {
            throw new RuleViolationException("ROLL_NOT_FROZEN", "The roll of the election has to be frozen first");
        }
    }

    private void rewriteTrustees(Election election, long actorMemberId, ElectionEventType eventType) {
        long electionId = election.id();
        LocalDate today = LocalDate.now(clock);
        Set<Long> candidates = candidateMemberIds(electionId);
        Map<Long, boolean[]> flags = new LinkedHashMap<>();

        for (TBodyMembership seat : memberships.findActiveByBodyId(election.kkwBodyId(), today)) {
            boolean[] f = flags.computeIfAbsent(seat.getMember().getId(), id -> new boolean[2]);
            f[0] |= "CHAIR".equals(seat.getMemberType().getCode());
            f[1] |= "VICE_CHAIR".equals(seat.getMemberType().getCode());
        }

        List<TrusteeRules.Member> commission = new ArrayList<>();

        flags.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> commission.add(
            new TrusteeRules.Member(e.getKey(), e.getValue()[0], e.getValue()[1], candidates.contains(e.getKey()),
                holdsItProxyMandate(e.getKey()))));

        TrusteeRules.Appointment appointment = TrusteeRules.appoint(commission);

        jdbc.sql("DELETE FROM election_trustees WHERE election_id = :id").param("id", electionId).update();

        for (Long memberId : appointment.trustees()) {
            insertTrustee(electionId, memberId, TrusteeRole.TRUSTEE, actorMemberId);
        }

        setThreshold(electionId, appointment.threshold());

        for (Long excluded : appointment.excluded()) {
            logEvent(electionId, ElectionEventType.TRUSTEE_EXCLUDED, actorMemberId, List.of("trustees"),
                Map.of("memberId", excluded), null, null);
        }

        logEvent(electionId, eventType, actorMemberId, List.of("trustees"),
            Map.of("trustees", (long) appointment.trustees().size(), "threshold", (long) appointment.threshold()),
            null, null);
    }

    private void excludeFromTrustees(Election election, long candidateMemberId, long actorMemberId) {
        Integer seated = jdbc.sql("SELECT COUNT(*) FROM election_trustees WHERE election_id = :election"
                + " AND member_id = :member")
                             .param("election", election.id())
                             .param("member", candidateMemberId)
                             .query(Integer.class)
                             .single();

        if (seated == 0 || !election.state().allowsTrusteeChanges()) {
            return;
        }

        try {
            rewriteTrustees(election, actorMemberId, ElectionEventType.TRUSTEES_APPOINTED);
        } catch (RuleViolationException unavailable) {
            jdbc.sql("DELETE FROM election_trustees WHERE election_id = :id").param("id", election.id()).update();
            setThreshold(election.id(), TrusteeRules.THRESHOLD);
            logEvent(election.id(), ElectionEventType.TRUSTEE_EXCLUDED, actorMemberId, List.of("trustees"),
                Map.of("memberId", candidateMemberId), null, null);
            logEvent(election.id(), ElectionEventType.TRUSTEES_SET, actorMemberId, List.of("trustees"), Map.of(), null,
                null);
        }
    }

    private void setThreshold(long electionId, int threshold) {
        jdbc.sql("UPDATE elections SET trustee_threshold = :threshold WHERE id = :id")
            .param("threshold", threshold)
            .param("id", electionId)
            .update();
    }

    private static @Nullable LocalDate termEnd(List<TBodyMembership> seated) {
        LocalDate end = null;

        for (TBodyMembership membership : seated) {
            if (membership.getValidTo() == null) {
                return null;
            }

            if (end == null || membership.getValidTo().isAfter(end)) {
                end = membership.getValidTo();
            }
        }

        return end;
    }

    private static void addIfDiffers(List<String> changed, String name, @Nullable Object before, @Nullable Object after) {
        if (before == null ? after != null : !before.equals(after)) {
            changed.add(name);
        }
    }

    private Candidacy candidacy(long electionId, long candidacyId) {
        return candidacies(electionId).stream()
                                      .filter(c -> c.id() == candidacyId)
                                      .findFirst()
                                      .orElseThrow(() -> new NotFoundException("Candidacy", candidacyId));
    }

    private Set<Long> candidateMemberIds(long electionId) {
        return new HashSet<>(jdbc.sql("SELECT DISTINCT candidate_member_id FROM election_candidacies"
                + " WHERE election_id = :id")
                                 .param("id", electionId)
                                 .query(Long.class)
                                 .list());
    }

    private boolean holdsItProxyMandate(long memberId) {
        return bodyMemberships.activeOf(memberId)
                              .stream()
                              .anyMatch(m -> kindOf(m.getBody()) == BodyKind.NATIONAL_IT_PROXY);
    }

    private void insertTrustee(long electionId, long memberId, TrusteeRole role, long actorMemberId) {
        jdbc.sql("INSERT INTO election_trustees (election_id, member_id, role, created_by_id)"
                + " VALUES (:election, :member, :role, :actor)")
            .param("election", electionId)
            .param("member", memberId)
            .param("role", role.name())
            .param("actor", actorMemberId)
            .update();
    }

    private void requireReadyToOpenNominations(Election election) {
        if (!election.schedule().complete()) {
            throw new RuleViolationException("SCHEDULE_INCOMPLETE", "The whole schedule must be set");
        }

        election.schedule().validate();

        ElectionParameters parameters = election.parameters();

        if (parameters == null) {
            throw new RuleViolationException("PARAMETERS_MISSING", "The parameters of the election are not set");
        }

        Integer trustees = jdbc.sql("SELECT COUNT(*) FROM election_trustees WHERE election_id = :id AND role = 'TRUSTEE'")
                               .param("id", election.id())
                               .query(Integer.class)
                               .single();

        if (trustees < TrusteeRules.MIN_TRUSTEES || election.trusteeThreshold() != TrusteeRules.threshold(trustees)) {
            throw new RuleViolationException("TRUSTEES_NOT_SET", "The trustees of the election are not set");
        }

        boolean targeted = questions(election.id()).stream()
                                                   .anyMatch(q -> Long.valueOf(parameters.targetBodyId())
                                                                      .equals(q.bodyId()));

        if (!targeted) {
            throw new RuleViolationException("TARGET_QUESTION_MISSING",
                "No question of the election fills the target organ");
        }
    }

    private void requireAllCandidaciesDecided(long electionId) {
        Integer undecided = jdbc.sql("SELECT COUNT(*) FROM election_candidacies WHERE election_id = :id"
                + " AND verification_decision IS NULL AND withdrawn_at IS NULL")
                                .param("id", electionId)
                                .query(Integer.class)
                                .single();

        if (undecided > 0) {
            throw new RuleViolationException("UNDECIDED_CANDIDACIES",
                "The commission has not decided on every candidacy");
        }
    }

    private List<CandidacyWarning> warningsFor(Election election, ElectionQuestion question, long candidateMemberId) {
        Long bodyId = question.bodyId();
        Long memberTypeId = question.memberTypeId();

        if (bodyId == null || memberTypeId == null) {
            return List.of();
        }

        LocalDate from = LocalDate.now(clock);
        Instant announcement = election.schedule().resultsAnnouncementAt();

        if (announcement != null) {
            LocalDate announced = announcement.atZone(ZoneOffset.UTC).toLocalDate();

            if (announced.isAfter(from)) {
                from = announced;
            }
        }

        List<CandidacyWarning> warnings = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (FunctionViolation violation : bodyMemberships.check(new AssignMembership(candidateMemberId, bodyId,
            memberTypeId, from, null)).violations()) {
            if (violation.code() != FunctionViolation.Code.INCOMPATIBLE_MEMBERSHIP) {
                continue;
            }

            String key = violation.conflictingBodyId() + ":" + violation.conflictingMembershipId();

            if (seen.add(key)) {
                warnings.add(new CandidacyWarning(CandidacyWarning.INCOMPATIBLE_MEMBERSHIP,
                    violation.conflictingBodyId(), violation.conflictingBodyName()));
            }
        }

        return warnings;
    }

    private static String warningsJson(List<CandidacyWarning> warnings) {
        StringBuilder json = new StringBuilder("[");

        for (int i = 0; i < warnings.size(); i++) {
            CandidacyWarning warning = warnings.get(i);

            if (i > 0) {
                json.append(',');
            }

            json.append("{\"code\":\"").append(warning.code()).append('"');

            if (warning.bodyId() != null) {
                json.append(",\"bodyId\":").append(warning.bodyId());
            }

            json.append('}');
        }

        return json.append(']').toString();
    }

    private void replaceQuestion(long electionId, TBody target, int seats, long actorMemberId) {
        Long memberTypeId = target.getBodyTemplate() == null ? null
            : memberTypes.findByBodyTemplateIdAndCode(target.getBodyTemplate().getId(), "MEMBER")
                         .map(TBodyTemplateMemberType::getId).orElse(null);

        jdbc.sql("DELETE FROM election_questions WHERE election_id = :id").param("id", electionId).update();

        jdbc.sql("""
            INSERT INTO election_questions (election_id, ordinal, title, body_id, member_type_id, seats,
                                            min_choices, max_choices)
            VALUES (:election, 1, :title, :body, :type, :seats, 0, :max)
            """)
            .param("election", electionId)
            .param("title", text(target.getName(), "QUESTION_TITLE", 200))
            .param("body", target.getId())
            .param("type", memberTypeId, Types.BIGINT)
            .param("seats", seats)
            .param("max", seats)
            .update();

        logEvent(electionId, ElectionEventType.QUESTIONS_SET, actorMemberId, List.of("questions"), Map.of(), null, null);
    }

    private void requireElectedOrgan(Election election, TBody target, BodyKind kind) {
        boolean allowed;

        if (election.districtBodyId() == null) {
            allowed = NATIONAL_ELECTED_KINDS.contains(kind);
        } else {
            TBody parent = target.getParentBody();
            allowed = kind == BodyKind.DISTRICT_BOARD && parent != null
                && parent.getId().equals(election.districtBodyId());
        }

        if (!allowed) {
            throw new RuleViolationException("TARGET_BODY_NOT_ELECTED",
                "The organ is not filled by an election of this kind");
        }
    }

    private @Nullable Long checkedDistrict(ElectionKind kind, @Nullable Long districtBodyId) {
        if ((kind == ElectionKind.SUPPLEMENTARY || kind == ElectionKind.BODY) && districtBodyId == null) return null;
        if (kind != ElectionKind.DISTRICT_ASSEMBLY && kind != ElectionKind.SUPPLEMENTARY && kind != ElectionKind.BODY) {
            if (districtBodyId != null) {
                throw new RuleViolationException("DISTRICT_NOT_ALLOWED", "Only elections to organs, district assemblies or supplementary elections have a district");
            }

            return null;
        }

        if (districtBodyId == null) {
            throw new RuleViolationException("DISTRICT_REQUIRED", "A district assembly election needs its district");
        }

        TBody district = bodies.findById(districtBodyId).orElseThrow(() -> new NotFoundException("Body", districtBodyId));

        if (kindOf(district) != BodyKind.DISTRICT) {
            throw new RuleViolationException("DISTRICT_INVALID", "The body is not a district");
        }

        return districtBodyId;
    }

    private static @Nullable BodyKind kindOf(TBody body) {
        return body.getBodyTemplate() == null ? null : body.getBodyTemplate().getKind();
    }

    private Election load(long electionId, boolean forUpdate) {
        return jdbc.sql(SELECT_ELECTION + " WHERE id = :id" + (forUpdate ? " FOR UPDATE" : ""))
                   .param("id", electionId)
                   .query(DefaultElectionService::mapElection)
                   .optional()
                   .orElseThrow(() -> new NotFoundException("Election", electionId));
    }

    private void logEvent(
        long electionId,
        ElectionEventType type,
        long actorMemberId,
        Collection<String> fields,
        Map<String, Long> ids,
        @Nullable String reason,
        @Nullable String decisionReference
    ) {
        eventLog.log(electionId, type, actorMemberId, fields, ids, reason, decisionReference);
    }

    private static String text(@Nullable String value, String name, int max) {
        String text = optionalText(value, name, max);

        if (text == null) {
            throw new InvalidInputException(name + "_REQUIRED", name + " is required");
        }

        return text;
    }

    private static @Nullable String optionalText(@Nullable String value, String name, int max) {
        if (value == null || value.isBlank()) {
            return null;
        }

        String text = value.strip();

        if (text.length() > max) {
            throw new InvalidInputException(name + "_TOO_LONG", name + " is limited to " + max + " characters");
        }

        return text;
    }

    private static void addIfChanged(List<String> changed, String name, @Nullable Instant before, @Nullable Instant after) {
        if (before == null ? after != null : !before.equals(after)) {
            changed.add(name);
        }
    }

    private static JdbcClient.StatementSpec ts(JdbcClient.StatementSpec spec, String name, @Nullable Instant value) {
        return spec.param(name, value == null ? null : Timestamp.from(value), Types.TIMESTAMP);
    }

    private static @Nullable Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp timestamp = rs.getTimestamp(column);

        return timestamp == null ? null : timestamp.toInstant();
    }

    private static Election mapElection(ResultSet rs, int row) throws SQLException {
        return new Election(
            rs.getLong("id"),
            rs.getString("title"),
            ElectionKind.valueOf(rs.getString("kind")),
            rs.getObject("district_body_id", Long.class),
            rs.getLong("kkw_body_id"),
            rs.getString("decision_reference"),
            ElectionState.valueOf(rs.getString("state")),
            new ElectionSchedule(
                instant(rs, "nominations_open_at"),
                instant(rs, "nominations_close_at"),
                instant(rs, "verification_deadline_at"),
                instant(rs, "voting_open_at"),
                instant(rs, "voting_close_at"),
                instant(rs, "results_announcement_at"), instant(rs, "campaign_end_at"), rs.getBoolean("nominations_on_announcement")),
            rs.getInt("trustee_threshold"),
            rs.getString("belenios_uuid"),
            rs.getString("election_fingerprint"),
            instant(rs, "created_at"),
            rs.getObject("target_body_id", Long.class) == null ? null : new ElectionParameters(
                rs.getLong("target_body_id"),
                rs.getInt("seats_to_fill"),
                rs.getInt("seats_full"),
                rs.getObject("roll_date", LocalDate.class),
                rs.getBoolean("blank_vote"),
                TieRule.valueOf(rs.getString("tie_rule")),
                rs.getObject("min_turnout_percent", Integer.class),
                instant(rs, "parameters_set_at")),
            rs.getString("ballot_mode") == null ? null : BallotMode.valueOf(rs.getString("ballot_mode")));
    }

    private static Candidacy mapCandidacy(ResultSet rs, List<CandidacyWarning> warnings) throws SQLException {
        String decision = rs.getString("verification_decision");

        return new Candidacy(
            rs.getLong("id"),
            rs.getLong("election_id"),
            rs.getLong("question_id"),
            rs.getLong("candidate_member_id"),
            rs.getString("candidate_name"),
            rs.getLong("submitted_by_member_id"),
            instant(rs, "submitted_at"),
            instant(rs, "consent_at"),
            List.copyOf(warnings),
            decision == null ? null : VerificationDecision.valueOf(decision),
            instant(rs, "verification_decided_at"),
            rs.getString("verification_decision_reference"),
            rs.getString("verification_reason"),
            rs.getString("parity_group") == null ? null : ParityGroup.valueOf(rs.getString("parity_group")),
            instant(rs, "withdrawn_at"), rs.getString("withdrawal_reason"));
    }
}
