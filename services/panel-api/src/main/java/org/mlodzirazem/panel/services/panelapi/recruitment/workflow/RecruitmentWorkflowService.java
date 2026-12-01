/*
 * Copyright (C) 2025 Stowarzyszenie Młodzi Razem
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

package org.mlodzirazem.panel.services.panelapi.recruitment.workflow;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.DeclarationForm;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.RecruitmentAssessmentTrack;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.RecruitmentRejectionReason;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TRecruitmentCase;

import java.time.LocalDate;

public interface RecruitmentWorkflowService {
    TRecruitmentCase recordDeclaration(
        long caseId,
        long actorMemberId,
        DeclarationForm form,
        RecruitmentAssessmentTrack track,
        LocalDate receivedOn
    );

    TRecruitmentCase startProbation(long caseId, long actorMemberId);

    TRecruitmentCase extendAssessment(
        long caseId,
        long actorMemberId,
        long decidingBodyId,
        LocalDate decidedOn,
        String signature,
        @Nullable String note
    );

    TRecruitmentCase recordZoRecommendation(
        long caseId,
        long actorMemberId,
        long decidingBodyId,
        LocalDate decidedOn,
        String signature,
        @Nullable String note
    );

    TRecruitmentCase startZkVoting(long caseId, long actorMemberId);

    TRecruitmentCase recordZkApproval(
        long caseId,
        long actorMemberId,
        long decidingBodyId,
        LocalDate decidedOn,
        String signature,
        @Nullable String note
    );

    TRecruitmentCase recordTacitZkApproval(
        long caseId,
        long actorMemberId,
        long decidingBodyId,
        String protocolSignature,
        @Nullable String note
    );

    TRecruitmentCase recordAdmissionResolution(
        long caseId,
        long actorMemberId,
        long decidingBodyId,
        LocalDate decidedOn,
        String signature,
        @Nullable String note
    );

    TRecruitmentCase accept(long caseId, long actorMemberId, LocalDate acceptedOn, long acceptedMemberId);

    TRecruitmentCase reject(
        long caseId,
        long actorMemberId,
        long decidingBodyId,
        LocalDate decidedOn,
        RecruitmentRejectionReason reason,
        String signature,
        @Nullable String note
    );
}
