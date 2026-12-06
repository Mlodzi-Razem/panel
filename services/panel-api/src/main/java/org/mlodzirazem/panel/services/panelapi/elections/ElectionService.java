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

public interface ElectionService {
    List<Election> list();

    Election get(long electionId);

    Election createDraft(NewElection command, long actorMemberId);

    Election updateDraft(long electionId, UpdateElection command, long actorMemberId);

    Election setSchedule(long electionId, ScheduleChange command, long actorMemberId);

    List<ElectionQuestion> setQuestions(long electionId, List<QuestionDraft> questions, long actorMemberId);

    List<ElectionTrustee> setTrustees(long electionId, List<Long> memberIds, long actorMemberId);

    Election transition(long electionId, ElectionTransition command, long actorMemberId);

    Candidacy submitCandidacy(long electionId, NewCandidacy command, long actorMemberId);

    Candidacy recordConsent(long electionId, long candidacyId, long actorMemberId);

    Candidacy verifyCandidacy(long electionId, long candidacyId, VerifyCandidacy command, long actorMemberId);

    List<ElectionQuestion> questions(long electionId);

    List<ElectionTrustee> trustees(long electionId);

    List<Candidacy> candidacies(long electionId);

    List<ElectionEvent> events(long electionId);

    boolean isCommissionMember(long electionId, long memberId);

    boolean isVoter(long electionId, long memberId);

    Election setParameters(long electionId, SetParameters command, long actorMemberId);

    RollSummary freezeRoll(long electionId, String decisionReference, long actorMemberId);

    @Nullable RollSummary roll(long electionId);

    List<ElectionTrustee> appointTrustees(long electionId, long actorMemberId);

    ParityOverview parityOverview(long electionId);

    MandateParity declareMandateParity(long membershipId, ParityGroup group, String decisionReference,
                                       @Nullable String reason, long actorMemberId);

    List<MandateParity> mandateParities(long bodyId);
}
