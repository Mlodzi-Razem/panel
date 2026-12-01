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

package org.mlodzirazem.panel.services.panelapi.members;

import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMemberDistrictAffiliation;

import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AffiliationService {
    List<TMemberDistrictAffiliation> active(long memberId);

    MemberDistricts districtsOf(long memberId);

    Optional<TBody> primaryDistrict(long memberId);

    Optional<TBody> votingDistrict(long memberId);

    TMemberDistrictAffiliation setPrimaryDistrict(long memberId, long districtId, boolean keepPreviousAsSupporting);

    TMemberDistrictAffiliation setPrimaryDistrict(
        long memberId,
        long districtId,
        boolean keepPreviousAsSupporting,
        @Nullable LocalDate validFrom
    );

    TMemberDistrictAffiliation addSupportingDistrict(long memberId, long districtId, boolean votesHere);

    void endSupportingDistrict(long memberId, long districtId);

    void setVotingDistrict(long memberId, long districtId);
}
