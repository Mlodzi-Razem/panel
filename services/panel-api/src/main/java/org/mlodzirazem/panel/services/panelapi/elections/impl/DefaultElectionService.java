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
import org.mlodzirazem.panel.services.panelapi.elections.ElectionTransition;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionTrustee;
import org.mlodzirazem.panel.services.panelapi.elections.NewCandidacy;
import org.mlodzirazem.panel.services.panelapi.elections.NewElection;
import org.mlodzirazem.panel.services.panelapi.elections.QuestionDraft;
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
import java.util.Set;
import java.util.TreeSet;

@Service
@RequiredArgsConstructor
class DefaultElectionService implements ElectionService {
    private static final int MAX_QUESTIONS = 50;

    private static final String SELECT_ELECTION = """
        SELECT id, title, kind, district_body_id, kkw_body_id, decision_reference, state,
               nominations_open_at, nominations_close_at, verification_deadline_at, voting_open_at,
               voting_close_at, results_announcement_at, trustee_threshold, belenios_uuid, election_fingerprint,
               created_at
        FROM elections
        """;

    private static final String SELECT_CANDIDACY = """
        SELECT c.id, c.election_id, c.question_id, c.candidate_member_id,
               m.preferred_name_first || ' ' || m.preferred_name_last AS candidate_name,
               c.submitted_by_member_id, c.submitted_at, c.consent_at, c.verification_decision,
               c.verification_decided_at, c.verification_decision_reference, c.verification_reason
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

        if (command.districtBodyId() != null) {
            Long value = checkedDistrict(election.kind(), command.districtBodyId());

            if (!command.districtBodyId().equals(district)) {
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
                updated_at = now()
            WHERE id = :id
            """).param("id", electionId);
        update = ts(update, "nominationsOpenAt", schedule.nominationsOpenAt());
        update = ts(update, "nominationsCloseAt", schedule.nominationsCloseAt());
        update = ts(update, "verificationDeadlineAt", schedule.verificationDeadlineAt());
        update = ts(update, "votingOpenAt", schedule.votingOpenAt());
        update = ts(update, "votingCloseAt", schedule.votingCloseAt());
        update = ts(update, "resultsAnnouncementAt", schedule.resultsAnnouncementAt());
        update.update();

        logEvent(electionId, ElectionEventType.SCHEDULE_SET, actorMemberId, changed, Map.of(), reason, reference);

        return load(electionId, false);
    }

    @Override
    @Transactional
    public List<ElectionQuestion> setQuestions(long electionId, List<QuestionDraft> questions, long actorMemberId) {
        Election election = load(electionId, true);

        if (election.state() != ElectionState.DRAFT) {
            throw new ConflictException("ELECTION_NOT_DRAFT", "The questions are fixed once the election leaves draft");
        }

        if (questions.isEmpty() || questions.size() > MAX_QUESTIONS) {
            throw new RuleViolationException("QUESTIONS_COUNT_INVALID",
                "An election has between 1 and " + MAX_QUESTIONS + " questions");
        }

        List<String> titles = new ArrayList<>();

        for (QuestionDraft question : questions) {
            titles.add(validateQuestion(election, question));
        }

        jdbc.sql("DELETE FROM election_questions WHERE election_id = :id").param("id", electionId).update();

        for (int i = 0; i < questions.size(); i++) {
            QuestionDraft q = questions.get(i);

            jdbc.sql("""
                INSERT INTO election_questions (election_id, ordinal, title, body_id, member_type_id, seats,
                                                min_choices, max_choices)
                VALUES (:election, :ordinal, :title, :body, :type, :seats, :min, :max)
                """)
                .param("election", electionId)
                .param("ordinal", i + 1)
                .param("title", titles.get(i))
                .param("body", q.bodyId(), Types.BIGINT)
                .param("type", q.memberTypeId(), Types.BIGINT)
                .param("seats", q.seats())
                .param("min", q.minChoices())
                .param("max", q.maxChoices())
                .update();
        }

        logEvent(electionId, ElectionEventType.QUESTIONS_SET, actorMemberId, List.of("questions"), Map.of(), null, null);

        return questions(electionId);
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

        long authority = TrusteeRules.credentialAuthority(checked);

        jdbc.sql("DELETE FROM election_trustees WHERE election_id = :id").param("id", electionId).update();

        for (Long memberId : memberIds) {
            insertTrustee(electionId, memberId, TrusteeRole.TRUSTEE, actorMemberId);
        }

        insertTrustee(electionId, authority, TrusteeRole.CREDENTIAL_AUTHORITY, actorMemberId);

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
            case NOMINATIONS_OPEN -> requireReadyToOpenNominations(election);
            case READY -> requireAllCandidaciesDecided(electionId);
            case CANCELLED -> {
                if (reason == null || reference == null) {
                    throw new RuleViolationException("CHANGE_REASON_REQUIRED",
                        "Cancelling an election needs a reason and a decision reference");
                }
            }
            default -> {
            }
        }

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

        if (isCommissionMember(election, candidate.getId())) {
            throw new RuleViolationException("CANDIDATE_IS_COMMISSION_MEMBER",
                "A member of the commission of an election cannot be its candidate");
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
                                                     submitted_by_member_id, warnings)
                   VALUES (:election, :question, :candidate, :submitter, CAST(:warnings AS JSONB))
                   RETURNING id
                   """)
                      .param("election", electionId)
                      .param("question", question.id())
                      .param("candidate", candidate.getId())
                      .param("submitter", actorMemberId)
                      .param("warnings", warningsJson(warnings))
                      .query(Long.class)
                      .single();

        logEvent(electionId, ElectionEventType.CANDIDACY_SUBMITTED, actorMemberId, List.of("candidacy"),
            Map.of("candidacyId", id), null, null);

        return candidacy(electionId, id);
    }

    @Override
    @Transactional
    public Candidacy recordConsent(long electionId, long candidacyId, long actorMemberId) {
        Election election = load(electionId, true);
        Candidacy candidacy = candidacy(electionId, candidacyId);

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

            if (isCommissionMember(election, candidacy.candidateMemberId())) {
                throw new RuleViolationException("CANDIDATE_IS_COMMISSION_MEMBER",
                    "A member of the commission of an election cannot be its candidate");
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
                   SELECT id, event_type, actor_member_id, reason, decision_reference, created_at,
                          COALESCE((SELECT array_agg(f) FROM jsonb_array_elements_text(payload -> 'fields') AS f),
                                   CAST('{}' AS TEXT[])) AS fields
                   FROM election_events
                   WHERE election_id = :id
                   ORDER BY id
                   """)
                   .param("id", electionId)
                   .query((rs, n) -> new ElectionEvent(
                       rs.getLong("id"),
                       rs.getString("event_type"),
                       rs.getObject("actor_member_id", Long.class),
                       List.of((String[]) rs.getArray("fields").getArray()),
                       rs.getString("reason"),
                       rs.getString("decision_reference"),
                       instant(rs, "created_at")))
                   .list();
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

        if (questions(election.id()).isEmpty()) {
            throw new RuleViolationException("QUESTIONS_MISSING", "The election has no questions");
        }

        Integer trustees = jdbc.sql("SELECT COUNT(*) FROM election_trustees WHERE election_id = :id AND role = 'TRUSTEE'")
                               .param("id", election.id())
                               .query(Integer.class)
                               .single();
        Integer authorities = jdbc.sql("SELECT COUNT(*) FROM election_trustees WHERE election_id = :id"
                + " AND role = 'CREDENTIAL_AUTHORITY'")
                                  .param("id", election.id())
                                  .query(Integer.class)
                                  .single();

        if (trustees != TrusteeRules.TRUSTEE_COUNT || authorities != 1) {
            throw new RuleViolationException("TRUSTEES_NOT_SET", "The trustees of the election are not set");
        }
    }

    private void requireAllCandidaciesDecided(long electionId) {
        Integer undecided = jdbc.sql("SELECT COUNT(*) FROM election_candidacies WHERE election_id = :id"
                + " AND verification_decision IS NULL")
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

    private String validateQuestion(Election election, QuestionDraft question) {
        String title = text(question.title(), "QUESTION_TITLE", 200);

        if (question.seats() < 1 || question.seats() > 1000) {
            throw new RuleViolationException("SEATS_INVALID", "The number of seats must be between 1 and 1000");
        }

        if (question.minChoices() < 0 || question.maxChoices() < 1 || question.minChoices() > question.maxChoices()) {
            throw new RuleViolationException("CHOICES_INVALID", "The limits of choices are inconsistent");
        }

        Long bodyId = question.bodyId();

        if ((election.kind() == ElectionKind.BODY || question.memberTypeId() != null) && bodyId == null) {
            throw new RuleViolationException("QUESTION_BODY_REQUIRED", "The question needs the organ it fills");
        }

        if (bodyId != null) {
            TBody body = bodies.findById(bodyId).orElseThrow(() -> new NotFoundException("Body", bodyId));
            Long typeId = question.memberTypeId();

            if (typeId != null) {
                TBodyTemplateMemberType type = memberTypes.findById(typeId)
                                                          .orElseThrow(() -> new NotFoundException("Member type", typeId));

                if (body.getBodyTemplate() == null
                    || !type.getBodyTemplate().getId().equals(body.getBodyTemplate().getId())) {
                    throw new RuleViolationException("QUESTION_FUNCTION_MISMATCH",
                        "The function does not belong to the organ");
                }
            }
        }

        return title;
    }

    private @Nullable Long checkedDistrict(ElectionKind kind, @Nullable Long districtBodyId) {
        if (kind != ElectionKind.DISTRICT_ASSEMBLY) {
            if (districtBodyId != null) {
                throw new RuleViolationException("DISTRICT_NOT_ALLOWED", "Only a district assembly election has a district");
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
        jdbc.sql("""
                INSERT INTO election_events (election_id, event_type, actor_member_id, payload, reason, decision_reference)
                VALUES (:election, :type, :actor, CAST(:payload AS JSONB), :reason, :reference)
                """)
            .param("election", electionId)
            .param("type", type.name())
            .param("actor", actorMemberId)
            .param("payload", payload(fields, ids))
            .param("reason", reason, Types.VARCHAR)
            .param("reference", decisionReference, Types.VARCHAR)
            .update();
    }

    private static String payload(Collection<String> fields, Map<String, Long> ids) {
        StringBuilder json = new StringBuilder("{\"fields\":[");
        boolean first = true;

        for (String field : new TreeSet<>(fields)) {
            json.append(first ? "" : ",").append('"').append(field).append('"');
            first = false;
        }

        json.append("],\"ids\":{");
        first = true;

        for (Map.Entry<String, Long> id : new LinkedHashMap<>(ids).entrySet()) {
            json.append(first ? "" : ",").append('"').append(id.getKey()).append("\":").append(id.getValue());
            first = false;
        }

        return json.append("}}").toString();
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
                instant(rs, "results_announcement_at")),
            rs.getInt("trustee_threshold"),
            rs.getString("belenios_uuid"),
            rs.getString("election_fingerprint"),
            instant(rs, "created_at"));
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
            rs.getString("verification_reason"));
    }
}
