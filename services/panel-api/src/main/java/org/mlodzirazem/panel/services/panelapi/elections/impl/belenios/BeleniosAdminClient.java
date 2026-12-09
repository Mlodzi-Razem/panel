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
package org.mlodzirazem.panel.services.panelapi.elections.impl.belenios;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.List;
import java.util.Set;

public interface BeleniosAdminClient {
    AuthToken login();

    String createDraft(JsonNode draft);

    Versioned<JsonNode> draft(String uuid);

    void putDraft(String uuid, JsonNode draft, @Nullable String ifMatch);

    Versioned<List<Voter>> draftVoters(String uuid);

    void putDraftVoters(String uuid, List<Voter> voters, @Nullable String ifMatch);

    Versioned<DraftTrustees> draftTrustees(String uuid);

    void setTrusteesThreshold(String uuid, int threshold, @Nullable String ifMatch);

    void setTrusteesBasic(String uuid, @Nullable String ifMatch);

    void resetTrustees(String uuid, @Nullable String ifMatch);

    void addTrustee(String uuid, String address, String name, @Nullable String ifMatch);

    void deleteTrustee(String uuid, String address, @Nullable String ifMatch);

    DraftStatus draftStatus(String uuid);

    void generateCredentials(String uuid);

    void validateDraft(String uuid, @Nullable String ifMatch);

    Versioned<AutoDates> autoDates(String uuid);

    void putAutoDates(String uuid, AutoDates dates, @Nullable String ifMatch);

    Versioned<ElectionStatus> electionStatus(String uuid);

    void adminRequest(String uuid, AdminAction action, @Nullable String ifMatch);

    JsonNode trustees(String uuid);

    Roots roots(String uuid);

    JsonNode object(String uuid, String hash);

    @Nullable JsonNode result(String uuid);

    PartialDecryptions partialDecryptions(String uuid);

    Set<String> votedLogins(String uuid);

    record AuthToken(String token, Instant expiration) {
        @Override
        public String toString() {
            return "AuthToken[token=***, expiration=" + expiration + "]";
        }
    }

    record Versioned<T>(T value, String version) {
    }

    record Voter(@Nullable String address, @Nullable String login, @Nullable Long weight) {
        @Override
        public String toString() {
            return "Voter[***]";
        }
    }

    enum TrusteesMode {
        BASIC,
        THRESHOLD
    }

    record DraftTrustee(@Nullable String address, String name, @Nullable String token, @Nullable Integer state) {
        @Override
        public String toString() {
            return "DraftTrustee[name=" + name + ", state=" + state + ", token=***]";
        }
    }

    record DraftTrustees(TrusteesMode mode, @Nullable Integer threshold, List<DraftTrustee> trustees) {
    }

    record DraftStatus(
        int numVoters,
        boolean credentialsReady,
        @Nullable Integer credentialsLeft,
        boolean trusteesReady,
        boolean nhAndWeightsCompatible,
        boolean credentialAuthorityVisited,
        boolean privateCredentialsDownloaded,
        boolean voterAuthenticationVisited,
        int trusteesSetupStep,
        @Nullable String restrictedModeError
    ) {
    }

    record AutoDates(
        @Nullable Instant open,
        @Nullable Instant close,
        @Nullable Instant publish,
        @Nullable Instant gracePeriod
    ) {
    }

    enum ElectionPhase {
        DRAFT("Draft"),
        OPEN("Open"),
        CLOSED("Closed"),
        SHUFFLING("Shuffling"),
        ENCRYPTED_TALLY("EncryptedTally"),
        TALLIED("Tallied"),
        ARCHIVED("Archived");

        private final String wire;

        ElectionPhase(String wire) {
            this.wire = wire;
        }

        public String wire() {
            return wire;
        }

        static ElectionPhase fromWire(String wire) {
            for (ElectionPhase phase : values()) {
                if (phase.wire.equals(wire)) {
                    return phase;
                }
            }

            throw new IllegalArgumentException("Unknown Belenios election state");
        }
    }

    record ElectionStatus(
        ElectionPhase phase,
        boolean sealed,
        @Nullable Instant autoDeleteDate,
        @Nullable Instant autoArchiveDate
    ) {
    }

    enum AdminAction {
        OPEN("Open"),
        CLOSE("Close"),
        COMPUTE_ENCRYPTED_TALLY("ComputeEncryptedTally"),
        RELEASE_TALLY("ReleaseTally"),
        ARCHIVE("Archive");

        private final String wire;

        AdminAction(String wire) {
            this.wire = wire;
        }

        public String wire() {
            return wire;
        }
    }

    record Roots(
        @Nullable String setupData,
        @Nullable String lastBallotEvent,
        @Nullable String encryptedTally,
        @Nullable String lastShuffleEvent,
        @Nullable String lastPdEvent,
        @Nullable String result
    ) {
    }

    record PartialDecryptionTrustee(String address, String token, boolean done) {
        @Override
        public String toString() {
            return "PartialDecryptionTrustee[done=" + done + ", token=***]";
        }
    }

    record PartialDecryptions(List<PartialDecryptionTrustee> trustees, @Nullable Integer threshold) {
    }
}
