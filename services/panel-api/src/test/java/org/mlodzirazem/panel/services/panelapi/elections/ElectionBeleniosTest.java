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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.elections.impl.belenios.BeleniosAdminClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@TestPropertySource(properties = "panel.elections.protocol.voting-site-url=https://wybory.test/")
class ElectionBeleniosTest extends ElectionTestBase {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String UUID = "u1";

    static final BeleniosAdminClient CLIENT = mock(BeleniosAdminClient.class);

    @TestConfiguration
    static class Fake {
        @Bean
        @Primary
        BeleniosAdminClient fakeBelenios() {
            return CLIENT;
        }
    }

    @Autowired
    ElectionBeleniosService belenios;

    @Autowired
    ElectionResultService results;

    @BeforeEach
    void stubServer() throws Exception {
        reset(CLIENT);
        when(CLIENT.createDraft(any())).thenReturn(UUID);
        when(CLIENT.draft(UUID)).thenReturn(new BeleniosAdminClient.Versioned<>(
            JSON.readTree("{\"version\":1,\"owners\":[1],\"booth\":2,\"group\":\"Ed25519\"}"), "d1"));
        when(CLIENT.draftVoters(UUID)).thenReturn(new BeleniosAdminClient.Versioned<>(List.of(), "v1"));
        when(CLIENT.draftTrustees(UUID)).thenReturn(new BeleniosAdminClient.Versioned<>(
            new BeleniosAdminClient.DraftTrustees(BeleniosAdminClient.TrusteesMode.BASIC, null, List.of()), "t1"));
        when(CLIENT.autoDates(UUID)).thenReturn(new BeleniosAdminClient.Versioned<>(
            new BeleniosAdminClient.AutoDates(null, null, null, null), "a1"));
        when(CLIENT.trustees(UUID)).thenReturn(goodTrustees());
        when(CLIENT.draftStatus(UUID)).thenReturn(status(true, true));
    }

    private static BeleniosAdminClient.DraftStatus status(boolean trustees, boolean credentials) {
        return status(trustees, credentials, false);
    }

    private static BeleniosAdminClient.DraftStatus status(boolean trustees, boolean credentials, boolean downloaded) {
        return new BeleniosAdminClient.DraftStatus(1, credentials, null, trustees, true, false, downloaded, false, 1,
            null);
    }

    private static JsonNode goodTrustees() {
        return trustees("{\"name\":\"a\"},{\"name\":\"b\"},{\"name\":\"c\"}", 2);
    }

    private static JsonNode trustees(String keys, int threshold) {
        try {
            return JSON.readTree("[[\"Pedersen\",{\"threshold\":" + threshold + ",\"verification_keys\":[" + keys
                + "],\"certs\":[1,2,3]}]]");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Election readyElection() {
        Election election = nominationsOpen();
        long question = elections.questions(election.id()).getFirst().id();
        Candidacy one = elections.submitCandidacy(election.id(), candidacy(question, kandydat, ParityGroup.FEMALE),
            chair.getId());
        Candidacy two = elections.submitCandidacy(election.id(),
            candidacy(question, newMember("Olek", "Drugi", "mazowieckie"), ParityGroup.NON_FEMALE), chair.getId());

        elections.recordConsent(election.id(), one.id(), one.candidateMemberId());
        elections.recordConsent(election.id(), two.id(), two.candidateMemberId());
        move(election.id(), ElectionState.VERIFICATION);

        for (Candidacy candidacy : List.of(one, two)) {
            elections.verifyCandidacy(election.id(), candidacy.id(),
                new VerifyCandidacy(VerificationDecision.ACCEPTED, "KKW/22/2026", null), chair.getId());
        }

        return move(election.id(), ElectionState.READY);
    }

    private void prepareAwaitingConfirmations(Election election) {
        assertThatThrownBy(() -> belenios.setup(election.id(), chair.getId()))
            .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("code", "SETUP_AWAITING_PARTICIPANTS");
    }

    private void confirmAllKeys(Election election) {
        for (ElectionTrustee trustee : elections.trustees(election.id())) {
            if (trustee.role() == TrusteeRole.TRUSTEE) belenios.confirmKey(election.id(), trustee.memberId());
        }
    }

    private Election setupConfirmed(Election election) {
        prepareAwaitingConfirmations(election);
        confirmAllKeys(election);
        return belenios.setup(election.id(), chair.getId());
    }

    private List<String> types(long electionId) {
        return elections.events(electionId).stream().map(ElectionEvent::type).toList();
    }

    @Test
    void theSetupBuildsTheDraftStepByStepAndIsIdempotent() {
        Election election = readyElection();

        Election verified = setupConfirmed(election);

        assertThat(verified.beleniosUuid()).isEqualTo(UUID);
        assertThat(types(election.id())).contains("BELENIOS_DRAFT_CREATED", "BELENIOS_QUESTIONS_SET",
            "BELENIOS_VOTERS_SET", "BELENIOS_TRUSTEES_SET", "CREDENTIALS_SECRECY_VERIFIED", "BELENIOS_DATES_SET", "BELENIOS_VALIDATED", "SETUP_VERIFIED");
        verify(CLIENT).setTrusteesThreshold(UUID, 0, "t1");
        verify(CLIENT).setTrusteesThreshold(UUID, 2, "t1");
        verify(CLIENT, times(3)).addTrustee(eq(UUID), anyString(), anyString(), eq("t1"));
        verify(CLIENT).resetTrustees(UUID, "t1");
        verify(CLIENT).validateDraft(UUID, "d1");
        assertThat(belenios.setupStatus(election.id())).contains("SETUP_VERIFIED");

        belenios.setup(election.id(), chair.getId());

        verify(CLIENT, times(1)).createDraft(any());
        verify(CLIENT, times(1)).validateDraft(anyString(), any());
    }

    @Test
    void theSetupWaitsForTheTrustees() {
        Election election = readyElection();
        when(CLIENT.draftStatus(UUID)).thenReturn(status(false, true));

        assertThatThrownBy(() -> belenios.setup(election.id(), chair.getId()))
            .isInstanceOf(ConflictException.class)
            .hasFieldOrPropertyWithValue("code", "SETUP_AWAITING_PARTICIPANTS");
        assertThat(types(election.id())).contains("BELENIOS_DATES_SET")
            .doesNotContain("BELENIOS_VALIDATED", "SETUP_FAILED");
        verify(CLIENT, never()).validateDraft(anyString(), any());

        when(CLIENT.draftStatus(UUID)).thenReturn(status(true, true));

        prepareAwaitingConfirmations(election);
        assertThatThrownBy(() -> belenios.confirmKey(election.id(), kandydat.getId()))
            .isInstanceOf(org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException.class);
        long trustee = elections.trustees(election.id()).stream().filter(x -> x.role() == TrusteeRole.TRUSTEE).findFirst().orElseThrow().memberId();
        belenios.confirmKey(election.id(), trustee);
        assertThat(belenios.confirmKey(election.id(), trustee)).hasSize(1);
        prepareAwaitingConfirmations(election);
        verify(CLIENT, never()).validateDraft(anyString(), any());
        confirmAllKeys(election);
        assertThat(belenios.setup(election.id(), chair.getId()).beleniosUuid()).isEqualTo(UUID);
        verify(CLIENT, times(1)).resetTrustees(UUID, "t1");
        assertThat(types(election.id())).contains("BELENIOS_VALIDATED", "SETUP_VERIFIED");
        verify(CLIENT, times(1)).createDraft(any());
    }

    @Test
    void theCredentialsAreGeneratedOnceAndTheirSecrecyIsRecordedBeforeTheValidation() {
        Election election = readyElection();
        when(CLIENT.draftStatus(UUID)).thenReturn(status(true, false)).thenReturn(status(true, true));

        setupConfirmed(election);
        belenios.setup(election.id(), chair.getId());

        verify(CLIENT, times(1)).generateCredentials(UUID);

        List<String> order = types(election.id());

        assertThat(order).containsOnlyOnce("BELENIOS_CREDENTIALS_GENERATED", "CREDENTIALS_SECRECY_VERIFIED");
        assertThat(order.indexOf("BELENIOS_VOTERS_SET")).isLessThan(order.indexOf("BELENIOS_CREDENTIALS_GENERATED"));
        assertThat(order.indexOf("CREDENTIALS_SECRECY_VERIFIED")).isLessThan(order.indexOf("BELENIOS_VALIDATED"));
    }

    @Test
    void downloadedPrivateCredentialsBlockTheElectionAndTheValidation() {
        Election election = readyElection();
        when(CLIENT.draftStatus(UUID)).thenReturn(status(true, true, true));

        assertThatThrownBy(() -> belenios.setup(election.id(), chair.getId()))
            .isInstanceOf(RuleViolationException.class)
            .hasFieldOrPropertyWithValue("code", "CREDENTIALS_EXPOSED");
        assertThat(types(election.id())).contains("SETUP_FAILED")
            .doesNotContain("BELENIOS_VALIDATED", "CREDENTIALS_SECRECY_VERIFIED");
        verify(CLIENT, never()).validateDraft(anyString(), any());
        verify(CLIENT, never()).generateCredentials(anyString());

        assertThatThrownBy(() -> belenios.setup(election.id(), chair.getId()))
            .isInstanceOf(ConflictException.class)
            .hasFieldOrPropertyWithValue("code", "SETUP_DEFECTIVE");
    }

    @Test
    void theVotingLinkPointsAtTheElectionOnTheVotingSiteOnlyWhileItCanBeUsed() {
        Election election = readyElection();

        assertThat(belenios.votingUrl(elections.get(election.id()))).isNull();

        prepareAwaitingConfirmations(election);
        assertThat(belenios.votingUrl(elections.get(election.id()))).isNull();
        confirmAllKeys(election);
        belenios.setup(election.id(), chair.getId());

        assertThat(belenios.votingUrl(elections.get(election.id()))).isEqualTo("https://wybory.test/elections/u1/");
    }

    @Test
    void anElectionClosedBeforeItsOpeningDateIsNotTreatedAsFinished() {
        Election election = readyElection();
        setupConfirmed(election);
        when(CLIENT.autoDates(UUID)).thenReturn(new BeleniosAdminClient.Versioned<>(
            new BeleniosAdminClient.AutoDates(Instant.now().plusSeconds(3600), Instant.now().plusSeconds(7200), null,
                null), "a2"));
        when(CLIENT.electionStatus(UUID)).thenReturn(new BeleniosAdminClient.Versioned<>(
            new BeleniosAdminClient.ElectionStatus(BeleniosAdminClient.ElectionPhase.CLOSED, false, null, null), "s1"));

        belenios.syncOpenElections();

        assertThat(elections.get(election.id()).state()).isEqualTo(ElectionState.READY);
        assertThat(types(election.id())).doesNotContain("OPENED", "CLOSED");
    }

    @Test
    void theOpenElectionsFollowTheVotingServerWithoutAnyone() {
        Election election = readyElection();
        setupConfirmed(election);
        when(CLIENT.electionStatus(UUID)).thenReturn(new BeleniosAdminClient.Versioned<>(
            new BeleniosAdminClient.ElectionStatus(BeleniosAdminClient.ElectionPhase.OPEN, false, null, null), "s1"));

        belenios.syncOpenElections();

        assertThat(elections.get(election.id()).state()).isEqualTo(ElectionState.VOTING);
        assertThat(jdbc.queryForList("SELECT actor_member_id FROM election_events WHERE election_id = ?"
            + " AND event_type = 'OPENED'", Long.class, election.id())).containsExactly((Long) null);

        when(CLIENT.electionStatus(UUID)).thenReturn(new BeleniosAdminClient.Versioned<>(
            new BeleniosAdminClient.ElectionStatus(BeleniosAdminClient.ElectionPhase.CLOSED, false, null, null), "s2"));

        belenios.syncOpenElections();

        assertThat(elections.get(election.id()).state()).isEqualTo(ElectionState.VOTING_CLOSED);
    }

    @Test
    void countingWhileTheVotingServerIsStillOpenIsRefused() {
        Election election = readyElection();
        setupConfirmed(election);
        when(CLIENT.electionStatus(UUID)).thenReturn(new BeleniosAdminClient.Versioned<>(
            new BeleniosAdminClient.ElectionStatus(BeleniosAdminClient.ElectionPhase.CLOSED, false, null, null), "s1"));
        belenios.sync(election.id(), chair.getId());
        when(CLIENT.electionStatus(UUID)).thenReturn(new BeleniosAdminClient.Versioned<>(
            new BeleniosAdminClient.ElectionStatus(BeleniosAdminClient.ElectionPhase.OPEN, false, null, null), "s2"));

        assertThatThrownBy(() -> belenios.requestTally(election.id(), chair.getId()))
            .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("code", "VOTING_STILL_OPEN");
        verify(CLIENT, never()).adminRequest(eq(UUID), eq(BeleniosAdminClient.AdminAction.COMPUTE_ENCRYPTED_TALLY),
            anyString());
    }

    @Test
    void eachParticipantSeesOnlyTheirOwnLinks() {
        Election election = readyElection();
        when(CLIENT.draftStatus(UUID)).thenReturn(status(false, false));
        assertThatThrownBy(() -> belenios.setup(election.id(), chair.getId())).isInstanceOf(ConflictException.class);

        String chairAddress = jdbc.queryForObject("SELECT lower(domain_email) FROM members WHERE id = ?", String.class,
            chair.getId());
        String viceAddress = jdbc.queryForObject("SELECT lower(domain_email) FROM members WHERE id = ?", String.class,
            vice.getId());
        when(CLIENT.draftTrustees(UUID)).thenReturn(new BeleniosAdminClient.Versioned<>(
            new BeleniosAdminClient.DraftTrustees(BeleniosAdminClient.TrusteesMode.THRESHOLD, 2, List.of(
                new BeleniosAdminClient.DraftTrustee(chairAddress, "Cezary", "tokChair", 1),
                new BeleniosAdminClient.DraftTrustee(viceAddress, "Wiktor", "tokVice", 1))), "t2"));

        ElectionBeleniosService.Participation forChair = belenios.participation(election.id(), chair.getId(), true);

        assertThat(forChair.progress()).isEqualTo(new ElectionBeleniosService.SetupProgress(false, false));
        assertThat(forChair.tasks()).anySatisfy(task -> {
            assertThat(task.kind()).isEqualTo(ElectionBeleniosService.ParticipantTaskKind.TRUSTEE_KEYS);
            assertThat(task.url()).isEqualTo("https://wybory.test/trustee#generate/u1/tokChair");
            assertThat(task.done()).isFalse();
        });
        assertThat(forChair.tasks().stream().anyMatch(t -> t.url().contains("tokVice"))).isFalse();
        assertThat(forChair.tasks()).hasSize(1);
        assertThat(forChair.toString()).doesNotContain("tokChair");

        ElectionBeleniosService.Participation forCandidate = belenios.participation(election.id(), kandydat.getId(),
            false);

        assertThat(forCandidate.progress()).isNull();
        assertThat(forCandidate.tasks()).isEmpty();
    }

    @Test
    void theBallotIsAcceptanceWhenTheAcceptedCandidatesFitTheSeats() {
        Election election = readyElection();

        setupConfirmed(election);

        assertThat(elections.get(election.id()).ballotMode()).isEqualTo(BallotMode.ACCEPTANCE);
        assertThat(jdbc.queryForList("SELECT reason FROM election_events WHERE election_id = ?"
            + " AND event_type = 'BALLOT_MODE_SET'", String.class, election.id())).containsExactly("ACCEPTANCE");

        ArgumentCaptor<JsonNode> draft = ArgumentCaptor.forClass(JsonNode.class);
        verify(CLIENT).createDraft(draft.capture());

        assertThat(draft.getValue().path("questions").path("questions")).hasSize(2);
        assertThat(draft.getValue().path("questions").path("questions").get(0).path("answers")).hasSize(3);
    }

    @Test
    void theBallotIsPluralityWhenMoreCandidatesThanSeatsWereAccepted() {
        Election election = readyElection();
        jdbc.update("UPDATE elections SET seats_to_fill = 1 WHERE id = ?", election.id());

        setupConfirmed(election);

        assertThat(elections.get(election.id()).ballotMode()).isEqualTo(BallotMode.PLURALITY);

        ArgumentCaptor<JsonNode> draft = ArgumentCaptor.forClass(JsonNode.class);
        verify(CLIENT).createDraft(draft.capture());

        assertThat(draft.getValue().path("questions").path("questions")).hasSize(1);
        assertThat(draft.getValue().path("questions").path("questions").get(0).path("answers")).hasSize(2);
    }

    @Test
    void theElectionNeedsToBeReadyAndHaveAFrozenRollToBeSetUp() {
        Election election = nominationsOpen();

        assertThatThrownBy(() -> belenios.setup(election.id(), chair.getId())).isInstanceOf(ConflictException.class)
            .hasFieldOrPropertyWithValue("code", "ELECTION_NOT_READY");
        verify(CLIENT, never()).createDraft(any());
    }

    @Test
    void aServerTrusteeMakesTheElectionDefective() {
        Election election = readyElection();
        when(CLIENT.trustees(UUID)).thenReturn(trustees("{\"name\":\"a\"},{\"name\":\"server\"},{\"name\":\"c\"}", 2));
        when(CLIENT.electionStatus(UUID)).thenReturn(new BeleniosAdminClient.Versioned<>(
            new BeleniosAdminClient.ElectionStatus(BeleniosAdminClient.ElectionPhase.OPEN, false, null, null), "s1"));

        prepareAwaitingConfirmations(election);
        confirmAllKeys(election);
        assertThatThrownBy(() -> belenios.setup(election.id(), chair.getId())).isInstanceOf(RuleViolationException.class)
            .hasFieldOrPropertyWithValue("code", "BELENIOS_SETUP_DEFECTIVE");

        assertThat(types(election.id())).contains("SETUP_FAILED").doesNotContain("SETUP_VERIFIED");
        verify(CLIENT).adminRequest(UUID, BeleniosAdminClient.AdminAction.CLOSE, "s1");
        assertThatThrownBy(() -> belenios.setup(election.id(), chair.getId())).isInstanceOf(ConflictException.class)
            .hasFieldOrPropertyWithValue("code", "SETUP_DEFECTIVE");
        assertThatThrownBy(() -> belenios.sync(election.id(), chair.getId())).isInstanceOf(RuleViolationException.class)
            .hasFieldOrPropertyWithValue("code", "SETUP_NOT_VERIFIED");
    }

    @Test
    void theVotingRunsThroughTheTallyToAResultTheCommissionApproves() {
        Election election = readyElection();
        setupConfirmed(election);

        when(CLIENT.electionStatus(UUID)).thenReturn(new BeleniosAdminClient.Versioned<>(
            new BeleniosAdminClient.ElectionStatus(BeleniosAdminClient.ElectionPhase.OPEN, false, null, null), "s1"));
        assertThat(belenios.sync(election.id(), chair.getId()).state()).isEqualTo(ElectionState.VOTING);

        when(CLIENT.electionStatus(UUID)).thenReturn(new BeleniosAdminClient.Versioned<>(
            new BeleniosAdminClient.ElectionStatus(BeleniosAdminClient.ElectionPhase.CLOSED, false, null, null), "s2"));
        assertThat(belenios.requestTally(election.id(), chair.getId()).state()).isEqualTo(ElectionState.VOTING_CLOSED);
        verify(CLIENT).adminRequest(UUID, BeleniosAdminClient.AdminAction.COMPUTE_ENCRYPTED_TALLY, "s2");

        when(CLIENT.electionStatus(UUID)).thenReturn(new BeleniosAdminClient.Versioned<>(
            new BeleniosAdminClient.ElectionStatus(BeleniosAdminClient.ElectionPhase.ENCRYPTED_TALLY, false, null, null),
            "s3"));
        when(CLIENT.partialDecryptions(UUID)).thenReturn(new BeleniosAdminClient.PartialDecryptions(List.of(
            new BeleniosAdminClient.PartialDecryptionTrustee("a", "t", true),
            new BeleniosAdminClient.PartialDecryptionTrustee("b", "t", false),
            new BeleniosAdminClient.PartialDecryptionTrustee("c", "t", false)), 2));
        assertThatThrownBy(() -> belenios.requestTally(election.id(), chair.getId()))
            .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("code", "DECRYPTIONS_MISSING");
        verify(CLIENT, never()).adminRequest(eq(UUID), eq(BeleniosAdminClient.AdminAction.RELEASE_TALLY), anyString());

        when(CLIENT.partialDecryptions(UUID)).thenReturn(new BeleniosAdminClient.PartialDecryptions(List.of(
            new BeleniosAdminClient.PartialDecryptionTrustee("a", "t", true),
            new BeleniosAdminClient.PartialDecryptionTrustee("b", "t", true),
            new BeleniosAdminClient.PartialDecryptionTrustee("c", "t", false)), 2));
        belenios.requestTally(election.id(), chair.getId());
        verify(CLIENT).adminRequest(UUID, BeleniosAdminClient.AdminAction.RELEASE_TALLY, "s3");

        List<Candidacy> accepted = elections.candidacies(election.id());
        when(CLIENT.result(UUID)).thenReturn(null);
        assertThatThrownBy(() -> belenios.fetchResult(election.id(), chair.getId()))
            .isInstanceOf(ConflictException.class).hasFieldOrPropertyWithValue("code", "TALLY_NOT_READY");

        when(CLIENT.result(UUID)).thenAnswer(i -> JSON.readTree("{\"result\":[[30,10,0],[25,25,3]]}"));
        when(CLIENT.votedLogins(UUID)).thenReturn(Set.of("ktos@example.org"));

        ElectionResult result = belenios.fetchResult(election.id(), chair.getId());

        assertThat(result.status()).isEqualTo(ResultStatus.COMPUTED);
        assertThat(result.entries()).hasSize(2);
        assertThat(result.entries().getFirst().candidacyId()).isEqualTo(accepted.getFirst().id());
        assertThat(result.ballotMode()).isEqualTo(BallotMode.ACCEPTANCE);
        assertThat(result.entries().getFirst().votesFor()).isEqualTo(30);
        assertThat(result.entries().getFirst().votesAgainst()).isEqualTo(10);
        assertThat(result.entries().getFirst().outcome()).isEqualTo(ResultOutcome.ELECTED);
        assertThat(result.entries().getLast().outcome()).isEqualTo(ResultOutcome.REJECTED_BY_VOTERS);
        assertThat(result.votedCount()).isZero();
        assertThat(result.unfilled()).isEqualTo(election.parameters().seatsToFill() - 1);
        assertThat(types(election.id())).contains("OPENED", "CLOSED", "TALLY_REQUESTED", "TALLY_RELEASED",
            "RESULT_COMPUTED", "SEATS_UNFILLED");
        assertThat(elections.events(election.id()).toString()).doesNotContain("ktos@example.org");
        assertThat(belenios.turnout(election.id()).voted()).isZero();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<BeleniosAdminClient.Voter>> voters = ArgumentCaptor.forClass(List.class);
        verify(CLIENT, times(1)).putDraftVoters(eq(UUID), voters.capture(), eq("v1"));
        assertThat(voters.getValue()).isNotEmpty().allSatisfy(v -> assertThat(v.login()).isNull());
    }
}
