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
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.elections.AcceptanceVotes;
import org.mlodzirazem.panel.services.panelapi.elections.BallotMode;
import org.mlodzirazem.panel.services.panelapi.elections.Candidacy;
import org.mlodzirazem.panel.services.panelapi.elections.Election;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionBeleniosService;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionEventType;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionParameters;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionQuestion;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionResult;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionResultService;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionService;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionState;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionTrustee;
import org.mlodzirazem.panel.services.panelapi.elections.RollSummary;
import org.mlodzirazem.panel.services.panelapi.elections.TallyInput;
import org.mlodzirazem.panel.services.panelapi.elections.TrusteeRole;
import org.mlodzirazem.panel.services.panelapi.elections.TrusteeRules;
import org.mlodzirazem.panel.services.panelapi.elections.VerificationDecision;
import org.mlodzirazem.panel.services.panelapi.elections.impl.belenios.BeleniosAdminClient;
import org.mlodzirazem.panel.services.panelapi.elections.impl.belenios.BeleniosSetupGuard;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
class DefaultElectionBeleniosService implements ElectionBeleniosService {
    private static final List<ElectionEventType> SETUP_STEPS = List.of(
        ElectionEventType.BELENIOS_DRAFT_CREATED,
        ElectionEventType.BELENIOS_QUESTIONS_SET,
        ElectionEventType.BELENIOS_VOTERS_SET,
        ElectionEventType.BELENIOS_CREDENTIALS_GENERATED,
        ElectionEventType.BELENIOS_TRUSTEES_SET,
        ElectionEventType.BELENIOS_DATES_SET,
        ElectionEventType.CREDENTIALS_SECRECY_VERIFIED,
        ElectionEventType.BELENIOS_VALIDATED,
        ElectionEventType.SETUP_VERIFIED,
        ElectionEventType.SETUP_FAILED);

    private final BeleniosAdminClient belenios;
    private final ElectionService elections;
    private final ElectionResultService results;
    private final ElectionEventLog eventLog;
    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final ElectionProtocolProperties site;
    private final Clock clock;

    @Override
    public Election setup(long electionId, long actorMemberId) {
        Election election = elections.get(electionId);
        ElectionParameters parameters = election.parameters();

        if (election.state() != ElectionState.READY) {
            throw new ConflictException("ELECTION_NOT_READY", "The election is not ready for the setup");
        }

        if (parameters == null) {
            throw new RuleViolationException("PARAMETERS_MISSING", "The parameters of the election are not set");
        }

        RollSummary roll = elections.roll(electionId);

        if (roll == null) {
            throw new RuleViolationException("ROLL_NOT_FROZEN", "The roll of the election has to be frozen first");
        }

        if (eventLog.exists(electionId, ElectionEventType.SETUP_FAILED)) {
            throw new ConflictException("SETUP_DEFECTIVE", "The setup of this election failed and cannot be repeated");
        }

        if (eventLog.exists(electionId, ElectionEventType.SETUP_VERIFIED)) {
            return elections.get(electionId);
        }

        List<ElectionTrustee> trustees = elections.trustees(electionId);
        List<ElectionTrustee> serving = trustees.stream().filter(t -> t.role() == TrusteeRole.TRUSTEE).toList();
        int threshold = TrusteeRules.threshold(serving.size());
        ElectionQuestion question = elections.questions(electionId).stream()
                                             .filter(q -> Long.valueOf(parameters.targetBodyId()).equals(q.bodyId()))
                                             .findFirst()
                                             .orElseThrow(() -> new RuleViolationException("TARGET_QUESTION_MISSING",
                                                 "No question of the election fills the target organ"));
        List<Candidacy> accepted = accepted(electionId, question);

        if (accepted.isEmpty()) {
            throw new RuleViolationException("NO_ACCEPTED_CANDIDACIES", "No candidacy was accepted");
        }

        List<String> answers = accepted.stream().map(Candidacy::candidateName).toList();
        BallotMode mode = ballotMode(election, accepted.size(), parameters.seatsToFill(), actorMemberId);
        String uuid = election.beleniosUuid();

        if (uuid == null) {
            uuid = belenios.createDraft(mode == BallotMode.ACCEPTANCE
                ? BeleniosElectionMapper.newAcceptanceDraft(election.title(), answers)
                : BeleniosElectionMapper.newDraft(election.title(), answers, parameters.blankVote(),
                    parameters.seatsToFill()));
            String created = uuid;

            tx.executeWithoutResult(s -> {
                jdbc.sql("UPDATE elections SET belenios_uuid = :uuid, updated_at = now() WHERE id = :id")
                    .param("uuid", created)
                    .param("id", electionId)
                    .update();
                eventLog.log(electionId, ElectionEventType.BELENIOS_DRAFT_CREATED, actorMemberId, List.of("belenios"),
                    Map.of(), null, null);
            });
        }

        String draft = uuid;

        step(electionId, ElectionEventType.BELENIOS_QUESTIONS_SET, actorMemberId, Map.of(), () -> {
            BeleniosAdminClient.Versioned<JsonNode> current = belenios.draft(draft);

            belenios.putDraft(draft, mode == BallotMode.ACCEPTANCE
                ? BeleniosElectionMapper.withAcceptanceContent(current.value(), election.title(), answers)
                : BeleniosElectionMapper.withContent(current.value(), election.title(), answers,
                    parameters.blankVote(), parameters.seatsToFill()), current.version());
        });

        List<String> logins = rollLogins(electionId);

        step(electionId, ElectionEventType.BELENIOS_VOTERS_SET, actorMemberId, Map.of("voters", (long) logins.size()),
            () -> {
                BeleniosAdminClient.Versioned<List<BeleniosAdminClient.Voter>> current = belenios.draftVoters(draft);

                belenios.putDraftVoters(draft, logins.stream()
                                                     .map(l -> new BeleniosAdminClient.Voter(l, null, 1L))
                                                     .toList(), current.version());
            });

        step(electionId, ElectionEventType.BELENIOS_CREDENTIALS_GENERATED, actorMemberId, Map.of(), () -> {
            if (!belenios.draftStatus(draft).credentialsReady()) {
                belenios.generateCredentials(draft);
            }
        });

        Map<Long, String> addresses = memberLogins(serving);

        step(electionId, ElectionEventType.BELENIOS_TRUSTEES_SET, actorMemberId,
            Map.of("trustees", (long) serving.size(), "threshold", (long) threshold), () -> {
                belenios.resetTrustees(draft, belenios.draftTrustees(draft).version());
                belenios.setTrusteesThreshold(draft, 0, belenios.draftTrustees(draft).version());

                for (ElectionTrustee trustee : serving) {
                    belenios.addTrustee(draft, addresses.get(trustee.memberId()), trustee.memberName(),
                        belenios.draftTrustees(draft).version());
                }

                belenios.setTrusteesThreshold(draft, threshold, belenios.draftTrustees(draft).version());
            });

        step(electionId, ElectionEventType.BELENIOS_DATES_SET, actorMemberId, Map.of(), () -> {
            Instant open = election.schedule().votingOpenAt();
            Instant close = election.schedule().votingCloseAt();
            BeleniosAdminClient.Versioned<BeleniosAdminClient.AutoDates> current = belenios.autoDates(draft);

            belenios.putAutoDates(draft, new BeleniosAdminClient.AutoDates(open, close, null, null), current.version());
        });

        if (!eventLog.exists(electionId, ElectionEventType.BELENIOS_VALIDATED)) {
            BeleniosAdminClient.DraftStatus status = belenios.draftStatus(draft);

            if (status.privateCredentialsDownloaded()) {
                tx.executeWithoutResult(s -> eventLog.log(electionId, ElectionEventType.SETUP_FAILED, actorMemberId,
                    List.of("CREDENTIALS_DOWNLOADED"), Map.of(), null, null));

                throw new RuleViolationException("CREDENTIALS_EXPOSED",
                    "The private credentials were downloaded from the voting server; cancel the election and create a new one");
            }

            if (!status.trusteesReady()) {
                throw new ConflictException("SETUP_AWAITING_PARTICIPANTS",
                    "The trustees have not finished creating their keys on the voting server");
            }

            if (!status.credentialsReady()) {
                throw new ConflictException("SETUP_AWAITING_PARTICIPANTS",
                    "The voter credentials are not ready on the voting server");
            }

            if (keyConfirmations(electionId).size() != serving.size()) {
                throw new ConflictException("SETUP_AWAITING_PARTICIPANTS",
                    "All trustees must confirm that they have secured their keys");
            }

            tx.executeWithoutResult(s -> eventLog.log(electionId, ElectionEventType.CREDENTIALS_SECRECY_VERIFIED,
                actorMemberId, List.of("privateCredentialsDownloaded"), Map.of(), null, null));
        }

        step(electionId, ElectionEventType.BELENIOS_VALIDATED, actorMemberId, Map.of(),
            () -> belenios.validateDraft(draft, belenios.draft(draft).version()));

        List<BeleniosSetupGuard.Violation> violations = BeleniosSetupGuard.check(belenios.trustees(draft),
            serving.size(), threshold);

        if (!violations.isEmpty()) {
            List<String> codes = violations.stream().map(v -> v.code().name()).distinct().toList();

            tx.executeWithoutResult(s -> eventLog.log(electionId, ElectionEventType.SETUP_FAILED, actorMemberId, codes,
                Map.of(), null, null));

            try {
                belenios.adminRequest(draft, BeleniosAdminClient.AdminAction.CLOSE,
                    belenios.electionStatus(draft).version());
            } catch (RuntimeException ignored) {
            }

            throw new RuleViolationException("BELENIOS_SETUP_DEFECTIVE",
                "The election set up on the voting server does not meet the requirements");
        }

        tx.executeWithoutResult(s -> eventLog.log(electionId, ElectionEventType.SETUP_VERIFIED, actorMemberId,
            List.of("setup"), Map.of(), null, null));

        return elections.get(electionId);
    }

    @Override
    public Election sync(long electionId, long actorMemberId) {
        return synchronize(electionId, actorMemberId);
    }

    @Override
    public void syncOpenElections() {
        List<Long> ids = jdbc.sql("""
                SELECT id FROM elections
                WHERE belenios_uuid IS NOT NULL AND state IN ('READY', 'VOTING')
                ORDER BY id
                """)
            .query(Long.class)
            .list();

        for (Long id : ids) {
            if (!latestSetupVerified(id)) {
                continue;
            }

            try {
                synchronize(id, null);
            } catch (RuntimeException e) {
                log.warn("Election {} synchronisation with the voting server failed: {}", id,
                    e.getClass().getSimpleName());
            }
        }
    }

    private Election synchronize(long electionId, @Nullable Long actorMemberId) {
        Election election = elections.get(electionId);
        String uuid = election.beleniosUuid();

        if (uuid == null || (election.state() != ElectionState.READY && election.state() != ElectionState.VOTING)
            || !latestSetupVerified(election.id())) {
            return election;
        }

        BeleniosAdminClient.ElectionPhase phase = belenios.electionStatus(uuid).value().phase();

        if (phase == BeleniosAdminClient.ElectionPhase.CLOSED && election.state() == ElectionState.READY
            && notOpenedYet(uuid)) {
            return election;
        }

        boolean started = phase != BeleniosAdminClient.ElectionPhase.DRAFT;
        boolean finished = phase != BeleniosAdminClient.ElectionPhase.DRAFT
            && phase != BeleniosAdminClient.ElectionPhase.OPEN;

        if (election.state() == ElectionState.READY && started) {
            if (!latestSetupVerified(electionId)) {
                throw new RuleViolationException("SETUP_NOT_VERIFIED", "The setup of the election is not verified");
            }

            move(electionId, ElectionState.VOTING, ElectionEventType.OPENED, actorMemberId);
        }

        if (finished) {
            move(electionId, ElectionState.VOTING_CLOSED, ElectionEventType.CLOSED, actorMemberId);
        }

        return elections.get(electionId);
    }

    private boolean notOpenedYet(String uuid) {
        Instant open = belenios.autoDates(uuid).value().open();

        return open != null && clock.instant().isBefore(open);
    }

    @Override
    public Election requestTally(long electionId, long actorMemberId) {
        Election election = sync(electionId, actorMemberId);
        String uuid = election.beleniosUuid();

        if (uuid == null || election.state() != ElectionState.VOTING_CLOSED) {
            throw new ConflictException("ELECTION_NOT_CLOSED", "The voting of the election is not closed");
        }

        BeleniosAdminClient.Versioned<BeleniosAdminClient.ElectionStatus> status = belenios.electionStatus(uuid);

        switch (status.value().phase()) {
            case CLOSED -> {
                belenios.adminRequest(uuid, BeleniosAdminClient.AdminAction.COMPUTE_ENCRYPTED_TALLY, status.version());
                tx.executeWithoutResult(s -> eventLog.log(electionId, ElectionEventType.TALLY_REQUESTED, actorMemberId,
                    List.of("tally"), Map.of(), null, null));
            }
            case ENCRYPTED_TALLY -> {
                BeleniosAdminClient.PartialDecryptions decryptions = belenios.partialDecryptions(uuid);
                long done = decryptions.trustees().stream().filter(BeleniosAdminClient.PartialDecryptionTrustee::done)
                                       .count();
                int needed = decryptions.threshold() == null ? election.trusteeThreshold() : decryptions.threshold();

                if (done < needed) {
                    throw new ConflictException("DECRYPTIONS_MISSING",
                        "Not enough trustees have decrypted the result yet");
                }

                belenios.adminRequest(uuid, BeleniosAdminClient.AdminAction.RELEASE_TALLY, status.version());
                tx.executeWithoutResult(s -> eventLog.log(electionId, ElectionEventType.TALLY_RELEASED,
                    actorMemberId, List.of("tally"), Map.of("decryptions", done), null, null));
            }
            case DRAFT, OPEN -> throw new ConflictException("VOTING_STILL_OPEN",
                "The voting is still open on the voting server");
            default -> {
            }
        }

        return elections.get(electionId);
    }

    @Override
    public ElectionResult fetchResult(long electionId, long actorMemberId) {
        Election election = sync(electionId, actorMemberId);
        String uuid = election.beleniosUuid();
        ElectionParameters parameters = election.parameters();

        if (uuid == null || parameters == null || election.state() != ElectionState.VOTING_CLOSED) {
            throw new ConflictException("ELECTION_NOT_CLOSED", "The voting of the election is not closed");
        }

        JsonNode raw = belenios.result(uuid);

        if (raw == null) {
            throw new ConflictException("TALLY_NOT_READY", "The result of the election is not published yet");
        }

        ElectionQuestion question = elections.questions(electionId).stream()
                                             .filter(q -> Long.valueOf(parameters.targetBodyId()).equals(q.bodyId()))
                                             .findFirst()
                                             .orElseThrow(() -> new RuleViolationException("TARGET_QUESTION_MISSING",
                                                 "No question of the election fills the target organ"));
        List<Candidacy> accepted = accepted(electionId, question);
        Turnout turnout = turnout(electionId);

        if (election.ballotMode() == BallotMode.ACCEPTANCE) {
            List<AcceptanceVotes> counts = BeleniosElectionMapper.parseAcceptanceResult(raw, accepted.size());
            Map<Long, AcceptanceVotes> byCandidacy = new LinkedHashMap<>();
            Map<Long, Integer> margins = new LinkedHashMap<>();

            for (int i = 0; i < accepted.size(); i++) {
                byCandidacy.put(accepted.get(i).id(), counts.get(i));
                margins.put(accepted.get(i).id(), counts.get(i).margin());
            }

            return results.record(electionId, new TallyInput(margins, null, turnout.voted(), byCandidacy),
                actorMemberId);
        }

        BeleniosElectionMapper.Parsed parsed = BeleniosElectionMapper.parseResult(raw, accepted.size(),
            parameters.blankVote());
        Map<Long, Integer> votes = new LinkedHashMap<>();

        for (int i = 0; i < accepted.size(); i++) {
            votes.put(accepted.get(i).id(), parsed.votes().get(i));
        }

        return results.record(electionId, new TallyInput(votes, parsed.blank(), turnout.voted()), actorMemberId);
    }

    @Override
    public Participation participation(long electionId, long memberId, boolean commission) {
        Election election = elections.get(electionId);
        String uuid = election.beleniosUuid();
        boolean preparing = uuid != null && election.state() == ElectionState.READY
            && !eventLog.exists(electionId, ElectionEventType.BELENIOS_VALIDATED);
        BeleniosAdminClient.DraftStatus status = preparing ? belenios.draftStatus(uuid) : null;
        SetupProgress progress = commission && status != null
            ? new SetupProgress(status.trusteesReady(), status.credentialsReady())
            : null;
        List<ElectionTrustee> mine = elections.trustees(electionId).stream()
                                              .filter(t -> t.memberId() == memberId)
                                              .toList();

        if (uuid == null || mine.isEmpty() || site.votingSiteUrl().isEmpty()) {
            return new Participation(progress, List.of());
        }

        boolean trustee = mine.stream().anyMatch(t -> t.role() == TrusteeRole.TRUSTEE);
        String address = memberLogins(mine.subList(0, 1)).get(memberId);
        List<ParticipantTask> tasks = new ArrayList<>();

        if (status != null && trustee) {
            belenios.draftTrustees(uuid).value().trustees().stream()
                    .filter(t -> t.token() != null && address.equalsIgnoreCase(t.address()))
                    .findFirst()
                    .ifPresent(t -> tasks.add(new ParticipantTask(ParticipantTaskKind.TRUSTEE_KEYS,
                        link("trustee#generate", uuid, t.token()), status.trusteesReady())));
        }

        if (trustee && election.state() == ElectionState.VOTING_CLOSED
            && belenios.electionStatus(uuid).value().phase() == BeleniosAdminClient.ElectionPhase.ENCRYPTED_TALLY) {
            belenios.partialDecryptions(uuid).trustees().stream()
                    .filter(t -> address.equalsIgnoreCase(t.address()))
                    .findFirst()
                    .ifPresent(t -> tasks.add(new ParticipantTask(ParticipantTaskKind.TRUSTEE_DECRYPTION,
                        link("trustee#decrypt", uuid, t.token()), t.done())));
        }

        return new Participation(progress, List.copyOf(tasks));
    }

    @Override
    public @Nullable String votingUrl(Election election) {
        if (election.beleniosUuid() == null || site.votingSiteUrl().isEmpty()
            || (election.state() != ElectionState.READY && election.state() != ElectionState.VOTING)) {
            return null;
        }

        return site.votingSiteUrl() + "/elections/" + election.beleniosUuid() + "/";
    }

    private String link(String page, String uuid, String token) {
        return site.votingSiteUrl() + "/" + page + "/" + uuid + "/" + token;
    }

    @Override
    public Turnout turnout(long electionId) {
        Election election = elections.get(electionId);
        String uuid = election.beleniosUuid();
        List<String> roll = rollLogins(electionId);

        if (uuid == null) {
            return new Turnout(0, roll.size());
        }

        Set<String> voted = new HashSet<>(belenios.votedLogins(uuid));
        int count = (int) roll.stream().filter(voted::contains).count();

        return new Turnout(count, roll.size());
    }

    @Override
    public List<KeyConfirmation> keyConfirmations(long electionId) {
        return jdbc.sql("SELECT member_id, confirmed_at FROM election_trustee_key_confirmations WHERE election_id=:id ORDER BY member_id")
            .param("id", electionId).query((rs,n)->new KeyConfirmation(rs.getLong("member_id"),rs.getTimestamp("confirmed_at").toInstant())).list();
    }

    @Override
    public List<KeyConfirmation> confirmKey(long electionId, long actorMemberId) {
        Election election = elections.get(electionId);
        if (elections.trustees(electionId).stream().noneMatch(t->t.memberId()==actorMemberId && t.role()==TrusteeRole.TRUSTEE)) {
            throw new ForbiddenException("Potwierdzenie może złożyć wyłącznie powiernik we własnym imieniu.");
        }
        if (election.state()!=ElectionState.READY || election.beleniosUuid()==null
            || !eventLog.exists(electionId, ElectionEventType.BELENIOS_TRUSTEES_SET)
            || eventLog.exists(electionId, ElectionEventType.BELENIOS_VALIDATED)) {
            throw new ConflictException("KEY_CONFIRMATION_UNAVAILABLE", "Potwierdzenie klucza jest możliwe po przygotowaniu szkicu i przed zatwierdzeniem głosowania.");
        }
        if (!belenios.draftStatus(election.beleniosUuid()).trusteesReady()) {
            throw new ConflictException("TRUSTEES_NOT_READY", "Najpierw wszyscy powiernicy muszą ukończyć konfigurację kluczy w Beleniosie.");
        }
        tx.executeWithoutResult(s -> {
            jdbc.sql("INSERT INTO election_trustee_key_confirmations(election_id,member_id) VALUES (:id,:member) ON CONFLICT DO NOTHING")
                .param("id", electionId).param("member", actorMemberId).update();
        });
        return keyConfirmations(electionId);
    }

    @Override
    public List<String> setupStatus(long electionId) {
        List<String> names = SETUP_STEPS.stream().map(Enum::name).toList();

        return jdbc.sql("SELECT event_type FROM election_events WHERE election_id = :id ORDER BY id")
                   .param("id", electionId)
                   .query(String.class)
                   .list()
                   .stream()
                   .filter(names::contains)
                   .distinct()
                   .toList();
    }

    private void step(long electionId, ElectionEventType type, long actorMemberId, Map<String, Long> ids, Runnable call) {
        if (eventLog.exists(electionId, type)) {
            return;
        }

        call.run();

        tx.executeWithoutResult(s -> eventLog.log(electionId, type, actorMemberId, List.of("belenios"), ids, null,
            null));
    }

    private void move(long electionId, ElectionState target, ElectionEventType type, @Nullable Long actorMemberId) {
        tx.executeWithoutResult(s -> {
            jdbc.sql("UPDATE elections SET state = :state, updated_at = now() WHERE id = :id")
                .param("state", target.name())
                .param("id", electionId)
                .update();
            eventLog.log(electionId, type, actorMemberId, List.of("state"), Map.of(), null, null);
        });
    }

    private boolean latestSetupVerified(long electionId) {
        return jdbc.sql("""
                   SELECT event_type FROM election_events
                   WHERE election_id = :id AND event_type IN ('SETUP_VERIFIED', 'SETUP_FAILED')
                   ORDER BY id DESC LIMIT 1
                   """)
                   .param("id", electionId)
                   .query(String.class)
                   .optional()
                   .map(ElectionEventType.SETUP_VERIFIED.name()::equals)
                   .orElse(false);
    }

    private BallotMode ballotMode(Election election, int acceptedCount, int seatsToFill, long actorMemberId) {
        if (election.ballotMode() != null) {
            return election.ballotMode();
        }

        BallotMode mode = BallotMode.forCandidates(acceptedCount, seatsToFill);

        tx.executeWithoutResult(s -> {
            int updated = jdbc.sql("""
                    UPDATE elections SET ballot_mode = :mode, updated_at = now()
                    WHERE id = :id AND ballot_mode IS NULL
                    """)
                .param("mode", mode.name())
                .param("id", election.id())
                .update();
            if (updated == 1) {
                eventLog.log(election.id(), ElectionEventType.BALLOT_MODE_SET, actorMemberId, List.of("ballotMode"),
                    Map.of(), mode.name(), null);
            }
        });

        return mode;
    }

    private List<Candidacy> accepted(long electionId, ElectionQuestion question) {
        return elections.candidacies(electionId).stream()
                        .filter(c -> c.questionId() == question.id() && c.decision() == VerificationDecision.ACCEPTED && c.withdrawnAt() == null)
                        .sorted(Comparator.comparingLong(Candidacy::id))
                        .toList();
    }

    private List<String> rollLogins(long electionId) {
        return jdbc.sql("""
                   SELECT e.login
                   FROM election_roll_entries e
                            JOIN election_roll_snapshots s ON s.id = e.snapshot_id
                   WHERE s.election_id = :id
                   ORDER BY e.id
                   """)
                   .param("id", electionId)
                   .query(String.class)
                   .list();
    }

    private Map<Long, String> memberLogins(List<ElectionTrustee> trustees) {
        List<Long> ids = trustees.stream().map(ElectionTrustee::memberId).toList();
        Map<Long, String> logins = new LinkedHashMap<>();

        for (Long id : ids) {
            String login = jdbc.sql("SELECT lower(domain_email) FROM members WHERE id = :id")
                               .param("id", id)
                               .query(String.class)
                               .optional()
                               .orElse(null);

            if (login == null || login.isBlank()) {
                throw new RuleViolationException("TRUSTEE_LOGIN_MISSING", "A trustee has no domain address");
            }

            logins.put(id, login);
        }

        return logins;
    }
}
