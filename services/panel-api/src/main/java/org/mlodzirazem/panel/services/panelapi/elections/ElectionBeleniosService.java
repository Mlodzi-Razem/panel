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

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.time.Instant;

public interface ElectionBeleniosService {
    Election setup(long electionId, long actorMemberId);

    Election sync(long electionId, long actorMemberId);

    void syncOpenElections();

    Election requestTally(long electionId, long actorMemberId);

    ElectionResult fetchResult(long electionId, long actorMemberId);

    Turnout turnout(long electionId);

    List<String> setupStatus(long electionId);

    List<KeyConfirmation> keyConfirmations(long electionId);

    List<KeyConfirmation> confirmKey(long electionId, long actorMemberId);

    record KeyConfirmation(long memberId, Instant confirmedAt) {}

    record Turnout(int voted, int rollSize) {
    }

    Participation participation(long electionId, long memberId, boolean commission);

    @Nullable String votingUrl(Election election);

    enum ParticipantTaskKind {
        TRUSTEE_KEYS,
        TRUSTEE_DECRYPTION
    }

    record ParticipantTask(ParticipantTaskKind kind, String url, boolean done) {
        @Override
        public String toString() {
            return "ParticipantTask[kind=" + kind + ", done=" + done + ", url=***]";
        }
    }

    record SetupProgress(boolean trusteesReady, boolean credentialsReady) {
    }

    record Participation(@Nullable SetupProgress progress, List<ParticipantTask> tasks) {
    }
}
