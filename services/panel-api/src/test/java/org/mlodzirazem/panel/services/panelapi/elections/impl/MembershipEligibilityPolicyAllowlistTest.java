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

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.elections.Election;
import org.mlodzirazem.panel.services.panelapi.elections.EligibleVoter;
import org.mlodzirazem.panel.services.panelapi.members.ElectoralRightsService;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MembershipEligibilityPolicyAllowlistTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-08T10:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

    private final ElectoralRightsService rights = mock(ElectoralRightsService.class);
    private final Election election = mock(Election.class);

    private MembershipEligibilityPolicy policy(ElectionRollProperties properties) {
        List<TMember> electorate = List.of(member(1, "000205"), member(2, "000300"), member(3, null));
        when(rights.nationalElectorate(any())).thenReturn(electorate);
        when(election.districtBodyId()).thenReturn(null);
        when(election.parameters()).thenReturn(null);
        return new MembershipEligibilityPolicy(rights, mock(TBodyRepository.class), CLOCK, properties);
    }

    private static TMember member(long id, String number) {
        TMember member = mock(TMember.class);
        when(member.getId()).thenReturn(id);
        when(member.getMemberId()).thenReturn(number);
        when(member.getDomainEmail()).thenReturn("m" + id + "@example.org");
        return member;
    }

    @Test
    void keepsTheWholeElectorateWithoutAnAllowlist() {
        var policy = policy(new ElectionRollProperties(false, List.of()));

        assertThat(policy.eligibleVoters(election, TODAY)).hasSize(3);
        assertThat(policy.code()).isEqualTo(MembershipEligibilityPolicy.CODE);
    }

    @Test
    void limitsTheRollToTheAllowlist() {
        var policy = policy(new ElectionRollProperties(true, List.of(" 000205 ")));

        assertThat(policy.eligibleVoters(election, TODAY)).extracting(EligibleVoter::memberId).containsExactly(1L);
        assertThat(policy.code()).isEqualTo(MembershipEligibilityPolicy.CODE + "_ALLOWLIST");
        assertThat(policy.isEligible(election, 1L, TODAY)).isTrue();
        assertThat(policy.isEligible(election, 2L, TODAY)).isFalse();
    }

    @Test
    void refusesToFreezeWhenTheAllowlistIsRequiredButEmpty() {
        var policy = policy(new ElectionRollProperties(true, List.of()));

        assertThatThrownBy(() -> policy.eligibleVoters(election, TODAY))
            .isInstanceOf(RuleViolationException.class)
            .hasMessageContaining("allowlist");
    }
}
