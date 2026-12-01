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

package org.mlodzirazem.panel.services.panelapi.recruitment;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.RecruitmentCaseStatus;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.RecruitmentRejectionReason;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TRecruitmentCase;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TRecruitmentCaseEvent;

import java.util.List;
import java.util.Map;

public interface RecruitmentCaseService {
    TRecruitmentCase create(NewRecruitmentCase newCase, long openedByMemberId);

    RecruitmentCaseUpdate update(long caseId, Map<RecruitmentCandidateField, @Nullable Object> changes,
                                 long actorMemberId);

    default TRecruitmentCase transition(long caseId, RecruitmentCaseStatus target,
                                        @Nullable RecruitmentRejectionReason reason, long actorMemberId) {
        return transition(caseId, target, reason, null, actorMemberId);
    }

    TRecruitmentCase transition(long caseId, RecruitmentCaseStatus target,
                                @Nullable RecruitmentRejectionReason reason, @Nullable String note,
                                long actorMemberId);

    TRecruitmentCaseEvent addNote(long caseId, String note, long actorMemberId);

    TRecruitmentCaseEvent sendReminder(long caseId, long actorMemberId);

    TRecruitmentCase get(long caseId);

    List<TRecruitmentCaseEvent> timeline(long caseId);

    List<RecruitmentCaseTransitionOption> availableTransitions(long caseId);
}
