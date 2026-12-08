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
package org.mlodzirazem.panel.services.panelapi.elections.impl;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.elections.Election;
import org.mlodzirazem.panel.services.panelapi.elections.EligibilityPolicy;
import org.mlodzirazem.panel.services.panelapi.elections.EligibleVoter;
import org.mlodzirazem.panel.services.panelapi.members.ElectoralRightsService;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(ElectionRollProperties.class)
class MembershipEligibilityPolicy implements EligibilityPolicy {
    static final String CODE = "ORDINARY_ACTIVE_V1";

    private final ElectoralRightsService rights;
    private final TBodyRepository bodies;
    private final Clock clock;
    private final ElectionRollProperties roll;

    @Override
    public String code() {
        return roll.rollAllowlist().isEmpty() ? CODE : CODE + "_ALLOWLIST";
    }

    @Override
    public List<EligibleVoter> eligibleVoters(Election election, LocalDate asOf) {
        if (asOf.isAfter(LocalDate.now(clock))) {
            throw new RuleViolationException("ROLL_DATE_IN_FUTURE", "The roll cannot be frozen before its roll date");
        }

        Long district = districtOf(election);
        List<TMember> electorate = district == null ? rights.nationalElectorate() : rights.districtElectorate(district);

        return allowed(electorate).stream()
                                  .map(member -> new EligibleVoter(member.getId(), login(member), district))
                                  .toList();
    }

    @Override
    public boolean isEligible(Election election, long memberId, LocalDate asOf) {
        if (!roll.rollAllowlist().isEmpty() || roll.rollAllowlistRequired()) {
            return eligibleVoters(election, LocalDate.now(clock)).stream().anyMatch(v -> v.memberId() == memberId);
        }

        Long district = districtOf(election);
        var memberRights = rights.rightsOf(memberId);

        return district == null ? memberRights.canVoteInNationalElection()
            : memberRights.canVoteInDistrictElection(district);
    }

    private @Nullable Long districtOf(Election election) {
        if (election.districtBodyId() != null) {
            return election.districtBodyId();
        }

        if (election.parameters() == null) {
            return null;
        }

        long targetId = election.parameters().targetBodyId();
        TBody target = bodies.findById(targetId).orElseThrow(() -> new NotFoundException("Body", targetId));

        if (target.getBodyTemplate() == null || !target.getBodyTemplate().getKind().isDistrictFunction()) {
            return null;
        }

        TBody parent = target.getParentBody();

        return target.isDistrict() ? target.getId() : parent == null ? null : parent.getId();
    }

    private List<TMember> allowed(List<TMember> electorate) {
        if (roll.rollAllowlist().isEmpty()) {
            if (roll.rollAllowlistRequired()) {
                throw new RuleViolationException("ROLL_ALLOWLIST_MISSING",
                    "This environment only freezes rolls limited to an allowlist, and the allowlist is empty");
            }

            return electorate;
        }

        var allowlist = roll.allowlist();
        return electorate.stream().filter(m -> m.getMemberId() != null && allowlist.contains(m.getMemberId())).toList();
    }

    private static @Nullable String login(TMember member) {
        String email = member.getDomainEmail();

        return email == null || email.isBlank() ? null : email.strip().toLowerCase(Locale.ROOT);
    }
}
