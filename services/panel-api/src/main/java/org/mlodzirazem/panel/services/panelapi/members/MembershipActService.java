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
package org.mlodzirazem.panel.services.panelapi.members;

import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.MembershipRemovalGround;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMemberMembershipAct;

import java.time.LocalDate;
import java.util.List;

public interface MembershipActService {
    record GrantSupporting(NewMember member, LocalDate grantedOn, String decisionReference) {
    }

    record GrantHonorary(NewMember member, LocalDate grantedOn, String decisionReference) {
    }

    record GrantHonoraryToMember(long memberId, LocalDate grantedOn, String decisionReference) {
    }

    record Remove(long memberId, MembershipRemovalGround ground, LocalDate removedOn, String decisionReference) {
    }

    record Reinstate(long memberId, LocalDate effectiveOn, String decisionReference, String reason) {
    }

    record ChangeMembershipType(
        long memberId,
        org.mlodzirazem.panel.services.panelapi.persistence.entity.member.MembershipType target,
        LocalDate effectiveOn,
        String decisionReference,
        String reason
    ) {
    }

    TMember grantSupporting(GrantSupporting grant);

    TMember grantHonorary(GrantHonorary grant);

    TMember grantHonoraryToMember(GrantHonoraryToMember grant);

    TMemberMembershipAct remove(Remove removal);

    TMemberMembershipAct reinstate(Reinstate reinstatement);

    TMemberMembershipAct changeMembershipType(ChangeMembershipType change);

    List<TMemberMembershipAct> history(long memberId);
}
