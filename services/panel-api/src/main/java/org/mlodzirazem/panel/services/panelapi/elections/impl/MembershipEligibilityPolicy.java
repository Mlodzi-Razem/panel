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
import org.mlodzirazem.panel.services.panelapi.elections.ElectionParameters;
import org.mlodzirazem.panel.services.panelapi.elections.EligibilityPolicy;
import org.mlodzirazem.panel.services.panelapi.elections.EligibleVoter;
import org.mlodzirazem.panel.services.panelapi.elections.RollExclusionReason;
import org.mlodzirazem.panel.services.panelapi.elections.RollPreview;
import org.mlodzirazem.panel.services.panelapi.elections.RollPreviewExcluded;
import org.mlodzirazem.panel.services.panelapi.elections.RollPreviewVoter;
import org.mlodzirazem.panel.services.panelapi.members.ElectoralAssessment;
import org.mlodzirazem.panel.services.panelapi.members.ElectoralRightsService;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.text.Collator;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(ElectionRollProperties.class)
class MembershipEligibilityPolicy implements EligibilityPolicy {
    private static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");

    static final String CODE = "ORDINARY_ACTIVE_V1";

    private final ElectoralRightsService rights;
    private final TBodyRepository bodies;
    private final Clock clock;
    private final ElectionRollProperties roll;

    private static final Collator COLLATOR = Collator.getInstance(Locale.forLanguageTag("pl"));

    private static final Comparator<RollPreviewVoter> BY_NAME = Comparator
        .comparing((RollPreviewVoter v) -> lastToken(v.name()), COLLATOR)
        .thenComparing(RollPreviewVoter::name, COLLATOR)
        .thenComparingLong(RollPreviewVoter::memberId);

    @Override
    public String code() {
        return roll.rollAllowlist().isEmpty() ? CODE : CODE + "_ALLOWLIST";
    }

    @Override
    public List<EligibleVoter> eligibleVoters(Election election, LocalDate asOf) {
        if (asOf.isAfter(LocalDate.now(clock.withZone(WARSAW)))) {
            throw new RuleViolationException("ROLL_DATE_IN_FUTURE", "The roll cannot be frozen before its roll date");
        }

        Long district = districtOf(election);
        List<TMember> electorate = district == null
            ? rights.nationalElectorate(asOf)
            : rights.districtElectorate(district, asOf);

        return allowed(electorate).stream()
                                  .map(member -> new EligibleVoter(member.getId(), login(member), district))
                                  .toList();
    }

    @Override
    public boolean isEligible(Election election, long memberId, LocalDate asOf) {
        if (!roll.rollAllowlist().isEmpty() || roll.rollAllowlistRequired()) {
            return eligibleVoters(election, LocalDate.now(clock.withZone(WARSAW))).stream().anyMatch(v -> v.memberId() == memberId);
        }

        Long district = districtOf(election);
        var memberRights = rights.rightsOf(memberId);

        return district == null ? memberRights.canVoteInNationalElection()
            : memberRights.canVoteInDistrictElection(district);
    }

    @Override
    public RollPreview preview(Election election) {
        ElectionParameters parameters = election.parameters();

        if (parameters == null) {
            throw new RuleViolationException("PARAMETERS_MISSING", "The parameters of the election are not set");
        }

        LocalDate today = LocalDate.now(clock.withZone(WARSAW));
        boolean future = parameters.rollDate().isAfter(today);
        LocalDate asOf = future ? today : parameters.rollDate();
        Long district = districtOf(election);
        Set<String> restriction = restriction();

        List<RollPreviewVoter> eligible = new ArrayList<>();
        List<RollPreviewVoter> missingAddress = new ArrayList<>();
        List<RollPreviewExcluded> excluded = new ArrayList<>();

        for (ElectoralAssessment a : rights.assess(district, asOf)) {
            List<RollExclusionReason> reasons = reasons(a, district, restriction);
            RollPreviewVoter voter = new RollPreviewVoter(a.member().getId(), a.member().getMemberId(), name(a.member()));

            if (!reasons.isEmpty()) {
                excluded.add(new RollPreviewExcluded(voter.memberId(), voter.memberNumber(), voter.name(), reasons));
            } else {
                eligible.add(voter);

                if (login(a.member()) == null) {
                    missingAddress.add(voter);
                }
            }
        }

        eligible.sort(BY_NAME);
        missingAddress.sort(BY_NAME);
        excluded.sort(Comparator.comparing(e -> new RollPreviewVoter(e.memberId(), e.memberNumber(), e.name()), BY_NAME));

        return new RollPreview(asOf, parameters.rollDate(), future, eligible.size(), excluded.size(), eligible,
            excluded, missingAddress);
    }

    private static List<RollExclusionReason> reasons(ElectoralAssessment a, @Nullable Long district,
                                                     @Nullable Set<String> restriction) {
        List<RollExclusionReason> reasons = new ArrayList<>();

        if (!a.ordinary()) {
            reasons.add(RollExclusionReason.NOT_ORDINARY);
        }

        if (!a.active()) {
            reasons.add(RollExclusionReason.NOT_ACTIVE);
        }

        if (a.suspended()) {
            reasons.add(RollExclusionReason.SUSPENDED);
        }

        if (a.feeArrears()) {
            reasons.add(RollExclusionReason.ARREARS);
        }

        if (district != null && !district.equals(a.primaryDistrictId())) {
            reasons.add(RollExclusionReason.NO_DISTRICT);
        }

        if (restriction != null && (a.member().getMemberId() == null || !restriction.contains(a.member().getMemberId()))) {
            reasons.add(RollExclusionReason.TEST_ALLOWLIST);
        }

        return reasons;
    }

    private @Nullable Set<String> restriction() {
        if (roll.rollAllowlist().isEmpty()) {
            if (roll.rollAllowlistRequired()) {
                throw new RuleViolationException("ROLL_ALLOWLIST_MISSING",
                    "This environment only freezes rolls limited to an allowlist, and the allowlist is empty");
            }

            return null;
        }

        return roll.allowlist();
    }

    private static String name(TMember member) {
        String preferred = member.getPreferredName();

        if (preferred != null && !preferred.isBlank()) {
            return preferred.strip();
        }

        String middle = member.getPreferredNameMiddle();

        return (member.getPreferredNameFirst() + " " + (middle == null || middle.isBlank() ? "" : middle + " ")
            + member.getPreferredNameLast()).strip();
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
        Set<String> allowlist = restriction();

        if (allowlist == null) {
            return electorate;
        }

        return electorate.stream().filter(m -> m.getMemberId() != null && allowlist.contains(m.getMemberId())).toList();
    }

    private static String lastToken(String name) {
        int space = name.lastIndexOf(' ');

        return space < 0 ? name : name.substring(space + 1);
    }

    private static @Nullable String login(TMember member) {
        String email = member.getDomainEmail();

        return email == null || email.isBlank() ? null : email.strip().toLowerCase(Locale.ROOT);
    }
}
