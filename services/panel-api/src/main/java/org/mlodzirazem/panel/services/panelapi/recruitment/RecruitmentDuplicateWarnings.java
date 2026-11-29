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

import java.util.List;

/**
 * Soft duplicate hints for a candidate e-mail, shown in the back office only (never on public pages, which stay
 * anti-enumeration). A hint never blocks anything: the same-district open-case block of the schema stays as it is.
 */
public interface RecruitmentDuplicateWarnings {
    enum Kind {
        /** The e-mail belongs to a member (domain e-mail, alias or private e-mail), of any district. */
        MEMBER,
        /** An open case with the same e-mail exists in another district. */
        OPEN_CASE_OTHER_DISTRICT,
        /** A submission with the same e-mail waits in the intake queue. */
        PENDING_INTAKE
    }

    record MemberRef(long id, @Nullable String memberNumber) {
    }

    record Warning(Kind kind, @Nullable String districtName, @Nullable MemberRef memberRef) {
    }

    /**
     * Compares case-insensitively and trimmed. {@code memberRefs} says whether the viewer may read members; without
     * it the hint carries the kind only.
     *
     * @param districtId the district the candidate applies to; open cases there are not reported (they are blocked)
     * @param excludeCaseId the case the e-mail belongs to, left out of the open-case lookup
     * @param excludeIntakeId the pending submission the e-mail belongs to, left out of the queue lookup
     */
    List<Warning> forEmail(@Nullable String email, @Nullable Long districtId, @Nullable Long excludeCaseId,
                           @Nullable Long excludeIntakeId, boolean memberRefs);
}
