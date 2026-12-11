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
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.InvalidInputException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.elections.AcceptanceVotes;
import org.mlodzirazem.panel.services.panelapi.elections.ApproveResult;
import org.mlodzirazem.panel.services.panelapi.elections.BallotMode;
import org.mlodzirazem.panel.services.panelapi.elections.Candidacy;
import org.mlodzirazem.panel.services.panelapi.elections.Election;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionEventType;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionKind;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionParameters;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionQuestion;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionResult;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionResultService;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionService;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionState;
import org.mlodzirazem.panel.services.panelapi.elections.ParityGroup;
import org.mlodzirazem.panel.services.panelapi.elections.ParityOverview;
import org.mlodzirazem.panel.services.panelapi.elections.ParityRules;
import org.mlodzirazem.panel.services.panelapi.elections.ResolveTie;
import org.mlodzirazem.panel.services.panelapi.elections.ResultEntry;
import org.mlodzirazem.panel.services.panelapi.elections.ResultOutcome;
import org.mlodzirazem.panel.services.panelapi.elections.ResultStatus;
import org.mlodzirazem.panel.services.panelapi.elections.RollSummary;
import org.mlodzirazem.panel.services.panelapi.elections.TallyInput;
import org.mlodzirazem.panel.services.panelapi.elections.VerificationDecision;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembership;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
class DefaultElectionResultService implements ElectionResultService {
    static final String ART_18_1_6 = "STATUTE_ART_18_1_6";
    static final int TERM_DAYS = 365;

    private static final Set<BodyKind> EXCLUSIVE_KINDS = Set.of(BodyKind.NATIONAL_BOARD, BodyKind.AUDIT_COMMISSION,
        BodyKind.PEER_COURT, BodyKind.ELECTORAL_COMMISSION, BodyKind.DISTRICT_BOARD);

    private final JdbcClient jdbc;
    private final ElectionService elections;
    private final BodyMembershipService bodyMemberships;
    private final ElectionEventLog eventLog;

    @Override
    @Transactional
    public ElectionResult record(long electionId, TallyInput tally, long actorMemberId) {
        Election election = lock(electionId);
        ElectionResult existing = result(electionId);

        if (existing != null) {
            return existing;
        }

        requireClosed(election);

        ElectionParameters parameters = requireParameters(election);
        ElectionQuestion question = targetQuestion(election, parameters);
        List<Candidacy> accepted = acceptedCandidacies(election, question);
        Set<Long> acceptedIds = accepted.stream().map(Candidacy::id).collect(Collectors.toSet());

        Map<Long, AcceptanceVotes> acceptance = tally.acceptance();
        BallotMode mode = acceptance == null ? BallotMode.PLURALITY : BallotMode.ACCEPTANCE;

        if ((election.ballotMode() == BallotMode.ACCEPTANCE) != (mode == BallotMode.ACCEPTANCE)) {
            throw new RuleViolationException("BALLOT_MODE_MISMATCH", "The tally does not match the ballot of the election");
        }

        for (Long id : tally.votesByCandidacy().keySet()) {
            if (!acceptedIds.contains(id)) {
                throw new InvalidInputException("TALLY_UNKNOWN_CANDIDACY", "The tally names an unknown candidacy");
            }
        }

        if (acceptance != null) {
            for (Map.Entry<Long, AcceptanceVotes> entry : acceptance.entrySet()) {
                AcceptanceVotes counts = entry.getValue();

                if (!acceptedIds.contains(entry.getKey())) {
                    throw new InvalidInputException("TALLY_UNKNOWN_CANDIDACY", "The tally names an unknown candidacy");
                }

                if (counts.forVotes() < 0 || counts.againstVotes() < 0 || counts.abstainVotes() < 0) {
                    throw new InvalidInputException("TALLY_INVALID", "A vote count cannot be negative");
                }
            }
        }

        ParityOverview overview = elections.parityOverview(electionId);

        if (!overview.membersWithoutDeclaration().isEmpty()) {
            throw new RuleViolationException(ParityRules.DECLARATION_MISSING,
                "A remaining mandate has no parity group: the commission has to enter it");
        }

        List<ParityRules.Candidate> candidates = new ArrayList<>();

        for (Candidacy candidacy : accepted) {
            if (candidacy.parityGroup() == null) {
                throw new RuleViolationException(ParityRules.DECLARATION_MISSING,
                    "A candidacy has no parity group");
            }

            int votes = acceptance == null
                ? tally.votesByCandidacy().getOrDefault(candidacy.id(), 0)
                : acceptance.getOrDefault(candidacy.id(), new AcceptanceVotes(0, 0, 0)).margin();

            if (votes < 0) {
                throw new InvalidInputException("TALLY_INVALID", "A vote count cannot be negative");
            }

            candidates.add(new ParityRules.Candidate(candidacy.id(), votes, candidacy.parityGroup()));
        }

        List<Long> tieOrder = tieOrder(electionId);
        ParityRules.Allocation allocation = ParityRules.allocate(candidates,
            new ParityRules.Remaining(overview.remainingFemale(), overview.remainingNonFemale()),
            parameters.seatsToFill(), parameters.seatsFull(), tieOrder);

        if (allocation.outcome() == ParityRules.Outcome.TIE_PENDING) {
            Map<String, Long> ids = new LinkedHashMap<>();
            int n = 1;

            for (Long id : allocation.tied()) {
                ids.put("candidacy" + n++, id);
            }

            eventLog.log(electionId, ElectionEventType.TIE_PENDING, actorMemberId, List.of("tie"), ids, null, null);

            return new ElectionResult(ResultStatus.TIE_PENDING, electionId, question.id(), parameters.seatsToFill(),
                parameters.seatsFull(), overview.cap(), allocation.unfilled(), tally.blankVotes(), tally.votedCount(),
                null, true, List.of(), allocation.tied(), null, null, null, mode);
        }

        RollSummary roll = elections.roll(electionId);
        Integer rollSize = roll == null ? null : roll.entriesCount();
        boolean quorum = quorumMet(parameters, tally.votedCount(), rollSize);

        long resultId = jdbc.sql("""
                            INSERT INTO election_results (election_id, question_id, seats_to_fill, seats_full, parity_cap,
                                                          unfilled, blank_votes, voted_count, roll_size, quorum_met,
                                                          computed_by_id, ballot_mode)
                            VALUES (:election, :question, :toFill, :full, :cap, :unfilled, :blank, :voted, :roll,
                                    :quorum, :actor, :mode)
                            RETURNING id
                            """)
                            .param("election", electionId)
                            .param("question", question.id())
                            .param("toFill", parameters.seatsToFill())
                            .param("full", parameters.seatsFull())
                            .param("cap", overview.cap())
                            .param("unfilled", allocation.unfilled())
                            .param("blank", tally.blankVotes(), Types.INTEGER)
                            .param("voted", tally.votedCount(), Types.INTEGER)
                            .param("roll", rollSize, Types.INTEGER)
                            .param("quorum", quorum)
                            .param("actor", actorMemberId)
                            .param("mode", mode.name())
                            .query(Long.class)
                            .single();

        insertEntries(resultId, allocation.elected(), ResultOutcome.ELECTED, acceptance);
        insertEntries(resultId, allocation.skippedForParity(), ResultOutcome.SKIPPED_PARITY, acceptance);
        insertEntries(resultId, allocation.notElected(), ResultOutcome.NOT_ELECTED, acceptance);

        eventLog.log(electionId, ElectionEventType.RESULT_COMPUTED, actorMemberId, List.of("result"),
            Map.of("resultId", resultId), null, null);

        if (allocation.unfilled() > 0) {
            eventLog.log(electionId, ElectionEventType.SEATS_UNFILLED, actorMemberId, List.of("seats"),
                Map.of("unfilled", (long) allocation.unfilled()), null, null);
        }

        return result(electionId);
    }

    @Override
    @Transactional
    public void resolveTie(long electionId, ResolveTie command, long actorMemberId) {
        Election election = lock(electionId);
        requireClosed(election);

        if (result(electionId) != null) {
            throw new ConflictException("RESULT_ALREADY_COMPUTED", "The result is already computed");
        }

        String reference = required(command.decisionReference(), "DECISION_REFERENCE", 200);
        String reason = required(command.reason(), "REASON", 500);
        List<Long> ordered = command.orderedCandidacyIds();

        if (ordered == null || ordered.size() < 2 || new HashSet<>(ordered).size() != ordered.size()) {
            throw new InvalidInputException("TIE_ORDER_INVALID", "The resolution ranks at least two distinct candidacies");
        }

        ElectionParameters parameters = requireParameters(election);
        ElectionQuestion question = targetQuestion(election, parameters);
        Set<Long> accepted = acceptedCandidacies(election, question).stream().map(Candidacy::id)
                                                                      .collect(Collectors.toSet());

        if (!accepted.containsAll(ordered)) {
            throw new InvalidInputException("TIE_ORDER_INVALID", "The resolution names an unknown candidacy");
        }

        int inserted = jdbc.sql("""
                           INSERT INTO election_tie_resolutions (election_id, ordered_candidacy_ids, decision_reference,
                                                                 reason, resolved_by_id)
                           VALUES (:election, CAST(:ids AS BIGINT[]), :reference, :reason, :actor)
                           ON CONFLICT (election_id) DO NOTHING
                           """)
                           .param("election", electionId)
                           .param("ids", ordered.stream().map(String::valueOf).collect(Collectors.joining(",", "{", "}")))
                           .param("reference", reference)
                           .param("reason", reason)
                           .param("actor", actorMemberId)
                           .update();

        if (inserted != 1) {
            throw new ConflictException("TIE_ALREADY_RESOLVED", "The tie of this election is already resolved");
        }

        eventLog.log(electionId, ElectionEventType.TIE_RESOLVED, actorMemberId, List.of("tie"),
            Map.of("candidacies", (long) ordered.size()), reason, reference);
    }

    @Override
    @Transactional
    public ElectionResult approve(long electionId, ApproveResult command, long actorMemberId) {
        Election election = lock(electionId);
        ElectionResult computed = result(electionId);

        if (computed == null) {
            throw new ConflictException("RESULT_NOT_COMPUTED", "The result of the election is not computed");
        }

        if (computed.status() == ResultStatus.APPROVED) {
            throw new ConflictException("RESULT_ALREADY_APPROVED", "The result is already approved");
        }

        requireClosed(election);

        if (!computed.quorumMet()) {
            throw new RuleViolationException("TURNOUT_BELOW_MINIMUM", "The turnout is below the required minimum");
        }

        String reference = required(command.decisionReference(), "DECISION_REFERENCE", 200);
        LocalDate termStart = command.termStart();

        if (termStart == null) {
            throw new RuleViolationException("TERM_START_REQUIRED", "The date of taking office is required");
        }

        ElectionParameters parameters = requireParameters(election);
        ElectionQuestion question = targetQuestion(election, parameters);

        if (question.memberTypeId() == null) {
            throw new RuleViolationException("QUESTION_FUNCTION_REQUIRED",
                "The question has no function to grant to the elected");
        }

        LocalDate validTo = termEnd(election, parameters, termStart);
        List<ResultEntry> elected = computed.entries().stream().filter(e -> e.outcome() == ResultOutcome.ELECTED).toList();

        for (ResultEntry entry : elected) {
            endPreviousPositions(electionId, entry.memberId(), parameters.targetBodyId(), termStart, reference,
                actorMemberId);

            long membershipId = bodyMemberships.assign(new AssignMembership(entry.memberId(), parameters.targetBodyId(),
                question.memberTypeId(), termStart, validTo, reference, command.confirmedWarnings()))
                                               .membership().getId();

            jdbc.sql("""
                INSERT INTO mandate_parity_declarations (body_membership_id, parity_group, source, candidacy_id,
                                                         declared_by_id)
                VALUES (:membership, :group, 'CANDIDACY', :candidacy, :actor)
                """)
                .param("membership", membershipId)
                .param("group", entry.group().name())
                .param("candidacy", entry.candidacyId())
                .param("actor", actorMemberId)
                .update();
        }

        jdbc.sql("""
            UPDATE election_results
            SET approved_at = now(), approved_by_id = :actor, approval_decision_reference = :reference,
                term_start = :termStart
            WHERE election_id = :election
            """)
            .param("actor", actorMemberId)
            .param("reference", reference)
            .param("termStart", termStart)
            .param("election", electionId)
            .update();

        jdbc.sql("UPDATE elections SET state = :state, updated_at = now() WHERE id = :id")
            .param("state", ElectionState.RESULT_PUBLISHED.name())
            .param("id", electionId)
            .update();

        eventLog.log(electionId, ElectionEventType.PROTOCOL_APPROVED, actorMemberId, List.of("result"), Map.of(), null,
            reference);
        eventLog.log(electionId, ElectionEventType.RESULT_PUBLISHED, actorMemberId, List.of("state"), Map.of(), null,
            reference);
        eventLog.log(electionId, ElectionEventType.MANDATES_GRANTED, actorMemberId, List.of("mandates"),
            Map.of("mandates", (long) elected.size(), "unfilled", (long) computed.unfilled()), null, reference);

        return result(electionId);
    }

    @Override
    @Transactional(readOnly = true)
    public @Nullable ElectionResult result(long electionId) {
        ElectionResult header = jdbc.sql("""
                                    SELECT question_id, seats_to_fill, seats_full, parity_cap, unfilled, blank_votes,
                                           voted_count, roll_size, quorum_met, approved_at,
                                           approval_decision_reference, term_start, ballot_mode
                                    FROM election_results
                                    WHERE election_id = :id
                                    """)
                                    .param("id", electionId)
                                    .query((rs, n) -> header(rs, electionId))
                                    .optional()
                                    .orElse(null);

        if (header == null) {
            return null;
        }

        List<ResultEntry> entries = jdbc.sql("""
                                        SELECT e.candidacy_id, c.candidate_member_id, e.votes, e.parity_group, e.outcome,
                                               e.votes_for, e.votes_against, e.votes_abstain,
                                               m.preferred_name_first || ' ' || m.preferred_name_last AS candidate_name
                                        FROM election_result_entries e
                                                 JOIN election_results r ON r.id = e.result_id
                                                 JOIN election_candidacies c ON c.id = e.candidacy_id
                                                 JOIN members m ON m.id = c.candidate_member_id
                                        WHERE r.election_id = :id
                                        ORDER BY e.votes DESC, e.votes_for DESC NULLS LAST, e.candidacy_id
                                        """)
                                        .param("id", electionId)
                                        .query((rs, n) -> new ResultEntry(
                                            rs.getLong("candidacy_id"),
                                            rs.getLong("candidate_member_id"),
                                            rs.getString("candidate_name"),
                                            rs.getInt("votes"),
                                            ParityGroup.valueOf(rs.getString("parity_group")),
                                            ResultOutcome.valueOf(rs.getString("outcome")),
                                            rs.getObject("votes_for", Integer.class),
                                            rs.getObject("votes_against", Integer.class),
                                            rs.getObject("votes_abstain", Integer.class)))
                                        .list();

        return new ElectionResult(header.status(), header.electionId(), header.questionId(), header.seatsToFill(),
            header.seatsFull(), header.parityCap(), header.unfilled(), header.blankVotes(), header.votedCount(),
            header.rollSize(), header.quorumMet(), entries, List.of(), header.approvedAt(),
            header.approvalDecisionReference(), header.termStart(), header.ballotMode());
    }

    private void endPreviousPositions(
        long electionId,
        long memberId,
        long targetBodyId,
        LocalDate termStart,
        String reference,
        long actorMemberId
    ) {
        for (TBodyMembership membership : bodyMemberships.activeOf(memberId)) {
            BodyKind kind = membership.getBody().getBodyTemplate() == null
                ? null : membership.getBody().getBodyTemplate().getKind();

            if (kind == null || !EXCLUSIVE_KINDS.contains(kind) || membership.getBody().getId() == targetBodyId
                || membership.isVoided()
                || (membership.getValidTo() != null && !membership.getValidTo().isAfter(termStart))) {
                continue;
            }

            bodyMemberships.end(membership.getId(), termStart, reference);

            eventLog.log(electionId, ElectionEventType.MANDATE_ENDED, actorMemberId, List.of("validTo"),
                Map.of("membershipId", membership.getId(), "memberId", memberId), ART_18_1_6, reference);
        }
    }

    private LocalDate termEnd(Election election, ElectionParameters parameters, LocalDate termStart) {
        LocalDate fallback = termStart.plusDays(TERM_DAYS);

        if (election.kind() != ElectionKind.SUPPLEMENTARY) {
            return fallback;
        }

        LocalDate end = null;

        for (TBodyMembership membership : bodyMemberships.activeIn(parameters.targetBodyId())) {
            if (membership.getValidTo() == null) {
                return fallback;
            }

            if (end == null || membership.getValidTo().isAfter(end)) {
                end = membership.getValidTo();
            }
        }

        return end == null || !end.isAfter(termStart) ? fallback : end;
    }

    private void insertEntries(
        long resultId,
        List<ParityRules.Candidate> candidates,
        ResultOutcome outcome,
        @Nullable Map<Long, AcceptanceVotes> acceptance
    ) {
        for (ParityRules.Candidate candidate : candidates) {
            AcceptanceVotes counts = acceptance == null ? null
                : acceptance.getOrDefault(candidate.candidacyId(), new AcceptanceVotes(0, 0, 0));
            ResultOutcome stored = counts != null && outcome == ResultOutcome.NOT_ELECTED && !counts.accepted()
                ? ResultOutcome.REJECTED_BY_VOTERS : outcome;

            jdbc.sql("""
                INSERT INTO election_result_entries (result_id, candidacy_id, votes, parity_group, outcome,
                                                     votes_for, votes_against, votes_abstain)
                VALUES (:result, :candidacy, :votes, :group, :outcome, :votesFor, :votesAgainst, :votesAbstain)
                """)
                .param("result", resultId)
                .param("candidacy", candidate.candidacyId())
                .param("votes", candidate.votes())
                .param("group", candidate.group().name())
                .param("outcome", stored.name())
                .param("votesFor", counts == null ? null : counts.forVotes(), Types.INTEGER)
                .param("votesAgainst", counts == null ? null : counts.againstVotes(), Types.INTEGER)
                .param("votesAbstain", counts == null ? null : counts.abstainVotes(), Types.INTEGER)
                .update();
        }
    }

    private List<Long> tieOrder(long electionId) {
        return jdbc.sql("SELECT unnest(ordered_candidacy_ids) FROM election_tie_resolutions WHERE election_id = :id")
                   .param("id", electionId)
                   .query(Long.class)
                   .list();
    }

    private static boolean quorumMet(ElectionParameters parameters, @Nullable Integer voted, @Nullable Integer rollSize) {
        Integer minimum = parameters.minTurnoutPercent();

        if (minimum == null) {
            return true;
        }

        return voted != null && rollSize != null && rollSize > 0 && (long) voted * 100 >= (long) minimum * rollSize;
    }

    private List<Candidacy> acceptedCandidacies(Election election, ElectionQuestion question) {
        return elections.candidacies(election.id()).stream()
                        .filter(c -> c.questionId() == question.id() && c.decision() == VerificationDecision.ACCEPTED && c.withdrawnAt() == null)
                        .toList();
    }

    private ElectionQuestion targetQuestion(Election election, ElectionParameters parameters) {
        return elections.questions(election.id()).stream()
                        .filter(q -> Long.valueOf(parameters.targetBodyId()).equals(q.bodyId()))
                        .findFirst()
                        .orElseThrow(() -> new RuleViolationException("TARGET_QUESTION_MISSING",
                            "No question of the election fills the target organ"));
    }

    private static ElectionParameters requireParameters(Election election) {
        ElectionParameters parameters = election.parameters();

        if (parameters == null) {
            throw new RuleViolationException("PARAMETERS_MISSING", "The parameters of the election are not set");
        }

        return parameters;
    }

    private static void requireClosed(Election election) {
        if (election.state() != ElectionState.VOTING_CLOSED) {
            throw new ConflictException("ELECTION_NOT_CLOSED", "The voting of the election is not closed");
        }
    }

    private Election lock(long electionId) {
        jdbc.sql("SELECT id FROM elections WHERE id = :id FOR UPDATE").param("id", electionId).query(Long.class)
            .optional();

        return elections.get(electionId);
    }

    private static String required(@Nullable String value, String name, int max) {
        if (value == null || value.isBlank()) {
            throw new InvalidInputException(name + "_REQUIRED", name + " is required");
        }

        String text = value.strip();

        if (text.length() > max) {
            throw new InvalidInputException(name + "_TOO_LONG", name + " is limited to " + max + " characters");
        }

        return text;
    }

    private static ElectionResult header(ResultSet rs, long electionId) throws SQLException {
        Timestamp approved = rs.getTimestamp("approved_at");
        Instant approvedAt = approved == null ? null : approved.toInstant();

        return new ElectionResult(
            approvedAt == null ? ResultStatus.COMPUTED : ResultStatus.APPROVED,
            electionId,
            rs.getLong("question_id"),
            rs.getInt("seats_to_fill"),
            rs.getInt("seats_full"),
            rs.getInt("parity_cap"),
            rs.getInt("unfilled"),
            rs.getObject("blank_votes", Integer.class),
            rs.getObject("voted_count", Integer.class),
            rs.getObject("roll_size", Integer.class),
            rs.getBoolean("quorum_met"),
            List.of(),
            List.of(),
            approvedAt,
            rs.getString("approval_decision_reference"),
            rs.getObject("term_start", LocalDate.class),
            rs.getString("ballot_mode") == null ? null : BallotMode.valueOf(rs.getString("ballot_mode")));
    }
}
