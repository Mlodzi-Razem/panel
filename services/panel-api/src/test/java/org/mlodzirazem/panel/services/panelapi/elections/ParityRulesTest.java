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

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.core.error.DomainException;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ParityRulesTest {
    private static final ParityGroup F = ParityGroup.FEMALE;
    private static final ParityGroup N = ParityGroup.NON_FEMALE;

    private static ParityRules.Candidate c(long id, int votes, ParityGroup group) {
        return new ParityRules.Candidate(id, votes, group);
    }

    private static List<Long> ids(List<ParityRules.Candidate> candidates) {
        return candidates.stream().map(ParityRules.Candidate::candidacyId).toList();
    }

    @Test
    void theCapIsHalfOfTheFullSeatsPlusOneRoundedDown() {
        assertThat(ParityRules.cap(7)).isEqualTo(4);
        assertThat(ParityRules.cap(5)).isEqualTo(3);
        assertThat(ParityRules.cap(9)).isEqualTo(5);
        assertThat(ParityRules.cap(4)).isEqualTo(3);
        assertThat(ParityRules.cap(2)).isEqualTo(2);
        assertThat(ParityRules.cap(1)).isEqualTo(1);
        assertThat(ParityRules.cap(6)).isEqualTo(4);
    }

    @Test
    void statutoryOrgansHaveFixedSizes() {
        assertThat(ParityRules.fullSeats(BodyKind.NATIONAL_BOARD)).contains(7);
        assertThat(ParityRules.fullSeats(BodyKind.AUDIT_COMMISSION)).contains(5);
        assertThat(ParityRules.fullSeats(BodyKind.PEER_COURT)).contains(9);
        assertThat(ParityRules.fullSeats(BodyKind.ELECTORAL_COMMISSION)).contains(5);
        assertThat(ParityRules.fullSeats(BodyKind.DISTRICT_BOARD)).isEmpty();
    }

    @Test
    void theOwnerExampleFillsTheSeatsWithinTheCap() {
        ParityRules.Remaining remaining = new ParityRules.Remaining(2, 3);

        ParityRules.Allocation allocation = ParityRules.allocate(List.of(c(1, 40, N), c(2, 35, N), c(3, 20, F)),
            remaining, 2, 7, List.of());

        assertThat(allocation.outcome()).isEqualTo(ParityRules.Outcome.ALLOCATED);
        assertThat(ids(allocation.elected())).containsExactly(1L, 3L);
        assertThat(ids(allocation.skippedForParity())).containsExactly(2L);
        assertThat(allocation.unfilled()).isZero();
    }

    @Test
    void withoutCandidatesOfTheOtherGroupASeatStaysUnfilled() {
        ParityRules.Allocation allocation = ParityRules.allocate(List.of(c(1, 40, N), c(2, 35, N)),
            new ParityRules.Remaining(2, 3), 2, 7, List.of());

        assertThat(allocation.outcome()).isEqualTo(ParityRules.Outcome.ALLOCATED);
        assertThat(ids(allocation.elected())).containsExactly(1L);
        assertThat(ids(allocation.skippedForParity())).containsExactly(2L);
        assertThat(allocation.unfilled()).isEqualTo(1);
    }

    @Test
    void anEqualVoteForTheLastSeatIsATieForTheCommission() {
        ParityRules.Remaining remaining = new ParityRules.Remaining(2, 3);
        List<ParityRules.Candidate> candidates = List.of(c(1, 40, N), c(2, 30, F), c(3, 30, F));

        ParityRules.Allocation pending = ParityRules.allocate(candidates, remaining, 2, 7, List.of());

        assertThat(pending.outcome()).isEqualTo(ParityRules.Outcome.TIE_PENDING);
        assertThat(pending.tied()).containsExactly(2L, 3L);

        ParityRules.Allocation resolved = ParityRules.allocate(candidates, remaining, 2, 7, List.of(3L, 2L));

        assertThat(resolved.outcome()).isEqualTo(ParityRules.Outcome.ALLOCATED);
        assertThat(ids(resolved.elected())).containsExactly(1L, 3L);
        assertThat(ids(resolved.notElected())).containsExactly(2L);
    }

    @Test
    void anEqualVoteBelowTheLimitIsNoTie() {
        ParityRules.Allocation allocation = ParityRules.allocate(List.of(c(1, 30, F), c(2, 30, N), c(3, 10, N)),
            new ParityRules.Remaining(0, 0), 3, 5, List.of());

        assertThat(allocation.outcome()).isEqualTo(ParityRules.Outcome.ALLOCATED);
        assertThat(ids(allocation.elected())).containsExactly(1L, 2L, 3L);
    }

    @Test
    void aTieThatTheCapSettlesDoesNotNeedTheCommission() {
        ParityRules.Allocation allocation = ParityRules.allocate(List.of(c(1, 30, N), c(2, 30, F)),
            new ParityRules.Remaining(0, 3), 1, 5, List.of());

        assertThat(allocation.outcome()).isEqualTo(ParityRules.Outcome.ALLOCATED);
        assertThat(ids(allocation.elected())).containsExactly(2L);
        assertThat(ids(allocation.skippedForParity())).containsExactly(1L);
    }

    @Test
    void anEqualVoteBetweenTheGroupsForOneSeatIsATie() {
        ParityRules.Allocation allocation = ParityRules.allocate(List.of(c(1, 30, N), c(2, 30, F)),
            new ParityRules.Remaining(0, 0), 1, 5, List.of());

        assertThat(allocation.outcome()).isEqualTo(ParityRules.Outcome.TIE_PENDING);
        assertThat(allocation.tied()).containsExactly(1L, 2L);
    }

    @Test
    void aCandidateWithoutVotesNeverGetsASeat() {
        ParityRules.Allocation allocation = ParityRules.allocate(List.of(c(1, 12, F), c(2, 0, N)),
            new ParityRules.Remaining(0, 0), 2, 5, List.of());

        assertThat(ids(allocation.elected())).containsExactly(1L);
        assertThat(ids(allocation.notElected())).containsExactly(2L);
        assertThat(allocation.unfilled()).isEqualTo(1);
    }

    @Test
    void remainingMembersAreCountedAndMissingDeclarationsBlock() {
        ParityRules.RemainingAssessment assessment = ParityRules.assessRemaining(7, List.of(F, N, N, N));

        assertThat(assessment.remaining()).isEqualTo(new ParityRules.Remaining(1, 3));
        assertThat(assessment.cap()).isEqualTo(4);
        assertThat(assessment.unreachable()).isFalse();
        assertThat(ParityRules.assessRemaining(7, List.of(N, N, N, N, N)).unreachable()).isTrue();

        assertThatThrownBy(() -> ParityRules.assessRemaining(7, Arrays.asList(F, null)))
            .isInstanceOf(DomainException.class)
            .hasFieldOrPropertyWithValue("code", "PARITY_DECLARATION_MISSING");
    }
}
