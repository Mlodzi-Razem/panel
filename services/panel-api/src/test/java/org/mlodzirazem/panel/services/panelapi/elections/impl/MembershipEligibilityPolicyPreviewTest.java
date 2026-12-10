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
import org.mlodzirazem.panel.services.panelapi.elections.ElectionParameters;
import org.mlodzirazem.panel.services.panelapi.elections.RollExclusionReason;
import org.mlodzirazem.panel.services.panelapi.elections.RollPreview;
import org.mlodzirazem.panel.services.panelapi.elections.RollPreviewExcluded;
import org.mlodzirazem.panel.services.panelapi.elections.TieRule;
import org.mlodzirazem.panel.services.panelapi.members.ElectoralAssessment;
import org.mlodzirazem.panel.services.panelapi.members.ElectoralRightsService;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MembershipEligibilityPolicyPreviewTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

    private final ElectoralRightsService rights = mock(ElectoralRightsService.class);

    private MembershipEligibilityPolicy policy(ElectionRollProperties properties) {
        TBodyRepository bodies = mock(TBodyRepository.class);
        when(bodies.findById(1L)).thenReturn(Optional.of(new TBody()));
        return new MembershipEligibilityPolicy(rights, bodies, CLOCK, properties);
    }

    private static Election election(LocalDate rollDate, Long district) {
        ElectionParameters parameters = new ElectionParameters(1L, 3, 5, rollDate, false, TieRule.KKW_DECISION, null,
            Instant.now(CLOCK));
        Election election = mock(Election.class);
        when(election.districtBodyId()).thenReturn(district);
        when(election.parameters()).thenReturn(parameters);
        return election;
    }

    private static TMember member(long id, String number, String first, String last, String email) {
        TMember member = new TMember();
        member.setId(id);
        member.setMemberId(number);
        member.setPreferredNameFirst(first);
        member.setPreferredNameLast(last);
        member.setDomainEmail(email);
        return member;
    }

    private static ElectoralAssessment assessment(TMember member, boolean ordinary, boolean active, boolean suspended,
                                                  boolean arrears, Long district) {
        return new ElectoralAssessment(member, ordinary, active, suspended, arrears, district);
    }

    @Test
    void listsEligibleExcludedWithReasonsAndMembersWithoutAddressSortedBySurname() {
        TMember zielinski = member(1, "000001", "Adam", "Zieliński", "a@example.org");
        TMember adamski = member(2, "000002", "Zofia", "Adamska", "z@example.org");
        TMember noAddress = member(3, "000003", "Ewa", "Kowalska", " ");
        TMember late = member(4, "000004", "Jan", "Spóźniony", "j@example.org");
        TMember supporting = member(5, "000005", "Wsparcie", "Boczne", "w@example.org");
        when(rights.assess(null, TODAY)).thenReturn(List.of(
            assessment(zielinski, true, true, false, false, null),
            assessment(adamski, true, true, false, false, null),
            assessment(noAddress, true, true, false, false, null),
            assessment(late, true, true, true, true, null),
            assessment(supporting, false, false, false, false, null)));

        RollPreview preview = policy(new ElectionRollProperties(false, List.of())).preview(election(TODAY, null));

        assertThat(preview.asOf()).isEqualTo(TODAY);
        assertThat(preview.rollDateInFuture()).isFalse();
        assertThat(preview.eligibleCount()).isEqualTo(3);
        assertThat(preview.eligible()).extracting(v -> v.memberId()).containsExactly(2L, 3L, 1L);
        assertThat(preview.missingAddress()).extracting(v -> v.memberId()).containsExactly(3L);
        assertThat(preview.excludedCount()).isEqualTo(2);
        assertThat(preview.excluded()).extracting(RollPreviewExcluded::memberId).containsExactly(5L, 4L);
        assertThat(preview.excluded().get(0).reasons())
            .containsExactly(RollExclusionReason.NOT_ORDINARY, RollExclusionReason.NOT_ACTIVE);
        assertThat(preview.excluded().get(1).reasons())
            .containsExactly(RollExclusionReason.SUSPENDED, RollExclusionReason.ARREARS);
    }

    @Test
    void theRollDateIsTodayInPolandShortlyAfterMidnight() {
        Clock justAfterMidnight = Clock.fixed(Instant.parse("2026-12-09T23:30:00Z"), ZoneOffset.UTC);
        TBodyRepository bodies = mock(TBodyRepository.class);
        when(bodies.findById(1L)).thenReturn(Optional.of(new TBody()));
        MembershipEligibilityPolicy policy = new MembershipEligibilityPolicy(rights, bodies, justAfterMidnight,
            new ElectionRollProperties(false, List.of()));
        when(rights.nationalElectorate(TODAY)).thenReturn(List.of());

        assertThat(policy.eligibleVoters(election(TODAY, null), TODAY)).isEmpty();
        assertThat(policy.preview(election(TODAY, null)).rollDateInFuture()).isFalse();
    }

    @Test
    void aFutureRollDateIsCountedOnTodayAndFlagged() {
        when(rights.assess(null, TODAY)).thenReturn(List.of());

        RollPreview preview = policy(new ElectionRollProperties(false, List.of()))
            .preview(election(TODAY.plusDays(5), null));

        assertThat(preview.asOf()).isEqualTo(TODAY);
        assertThat(preview.rollDate()).isEqualTo(TODAY.plusDays(5));
        assertThat(preview.rollDateInFuture()).isTrue();
    }

    @Test
    void aPastRollDateIsUsedAsTheAssessmentDay() {
        LocalDate past = TODAY.minusDays(7);
        when(rights.assess(null, past)).thenReturn(List.of());

        assertThat(policy(new ElectionRollProperties(false, List.of())).preview(election(past, null)).asOf())
            .isEqualTo(past);
    }

    @Test
    void districtElectionsMarkMembersWithoutThatDistrictAndTheAllowlistMarksTheRest() {
        TMember inside = member(1, "000205", "Ala", "Okręgowa", "a@example.org");
        TMember outside = member(2, "000300", "Ola", "Bezokręgu", "o@example.org");
        when(rights.assess(7L, TODAY)).thenReturn(List.of(
            assessment(inside, true, true, false, false, 7L),
            assessment(outside, true, true, false, false, null)));

        RollPreview preview = policy(new ElectionRollProperties(false, List.of("000205")))
            .preview(election(TODAY, 7L));

        assertThat(preview.eligible()).extracting(v -> v.memberId()).containsExactly(1L);
        assertThat(preview.excluded()).singleElement().satisfies(e -> {
            assertThat(e.memberId()).isEqualTo(2L);
            assertThat(e.reasons()).containsExactly(RollExclusionReason.NO_DISTRICT,
                RollExclusionReason.TEST_ALLOWLIST);
        });
    }

    @Test
    void anOutsideAllowlistMemberIsExcludedWithTheTestReason() {
        TMember outside = member(2, "000300", "Ola", "Poza", "o@example.org");
        when(rights.assess(null, TODAY)).thenReturn(List.of(assessment(outside, true, true, false, false, null)));

        RollPreview preview = policy(new ElectionRollProperties(false, List.of("000205"))).preview(election(TODAY, null));

        assertThat(preview.eligible()).isEmpty();
        assertThat(preview.excluded().getFirst().reasons()).containsExactly(RollExclusionReason.TEST_ALLOWLIST);
    }

    @Test
    void refusesWithoutParameters() {
        Election election = mock(Election.class);
        when(election.parameters()).thenReturn(null);

        assertThatThrownBy(() -> policy(new ElectionRollProperties(false, List.of())).preview(election))
            .isInstanceOf(RuleViolationException.class);
    }
}
