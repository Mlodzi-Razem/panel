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

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;

import java.time.LocalDate;
import java.util.List;

public interface ElectoralRightsService {
    ElectoralRights rightsOf(long memberId);

    boolean suspendedDuring(long memberId, LocalDate from, @Nullable LocalDate to);

    List<TMember> nationalElectorate();

    List<TMember> nationalElectorate(LocalDate asOf);

    List<TMember> districtElectorate(long districtId);

    List<TMember> districtElectorate(long districtId, LocalDate asOf);

    List<ElectoralAssessment> assess(@Nullable Long districtId, LocalDate asOf);

    List<TMember> delegateElectorate(long districtId);

    List<KkwDistrictFunction> kkwMembersWithDistrictFunctions();
}
