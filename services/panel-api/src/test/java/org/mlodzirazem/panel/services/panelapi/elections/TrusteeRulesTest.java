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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TrusteeRulesTest {
    private static TrusteeRules.Candidate member(long id) {
        return new TrusteeRules.Candidate(id, false, false, false);
    }

    private static TrusteeRules.Candidate chair(long id) {
        return new TrusteeRules.Candidate(id, true, false, false);
    }

    private static void assertCode(List<TrusteeRules.Candidate> candidates, String code) {
        assertThatThrownBy(() -> TrusteeRules.credentialAuthority(candidates))
            .isInstanceOf(DomainException.class)
            .hasFieldOrPropertyWithValue("code", code);
    }

    @Test
    void thresholdIsTwoOfThree() {
        assertThat(TrusteeRules.TRUSTEE_COUNT).isEqualTo(3);
        assertThat(TrusteeRules.THRESHOLD).isEqualTo(2);
    }

    @Test
    void theChairOfTheCommissionIsTheCredentialAuthority() {
        assertThat(TrusteeRules.credentialAuthority(List.of(member(1), chair(2), member(3)))).isEqualTo(2);
    }

    @Test
    void exactlyThreeTrusteesAreRequired() {
        assertCode(List.of(chair(1), member(2)), "TRUSTEES_COUNT_INVALID");
        assertCode(List.of(chair(1), member(2), member(3), member(4)), "TRUSTEES_COUNT_INVALID");
        assertCode(List.of(), "TRUSTEES_COUNT_INVALID");
    }

    @Test
    void aMemberIsATrusteeOnlyOnce() {
        assertCode(List.of(chair(1), member(2), member(2)), "TRUSTEES_DUPLICATE");
    }

    @Test
    void exactlyOneTrusteeIsTheChair() {
        assertCode(List.of(member(1), member(2), member(3)), "TRUSTEES_CHAIR_REQUIRED");
        assertCode(List.of(chair(1), chair(2), member(3)), "TRUSTEES_CHAIR_REQUIRED");
    }

    @Test
    void theItProxyIsNeverATrustee() {
        assertCode(List.of(chair(1), member(2), new TrusteeRules.Candidate(3, false, true, false)),
            "TRUSTEE_IS_IT_PROXY");
    }

    @Test
    void aCandidateIsNeverATrustee() {
        assertCode(List.of(chair(1), member(2), new TrusteeRules.Candidate(3, false, false, true)),
            "TRUSTEE_IS_CANDIDATE");
    }

    private static TrusteeRules.Member seat(long id, boolean chair, boolean vice, boolean candidate) {
        return new TrusteeRules.Member(id, chair, vice, candidate, false);
    }

    @Test
    void thresholdIsAMajorityBelowTheNumberOfTrustees() {
        assertThat(TrusteeRules.threshold(3)).isEqualTo(2);
        assertThat(TrusteeRules.threshold(4)).isEqualTo(3);
        assertThat(TrusteeRules.threshold(5)).isEqualTo(3);

        for (int n = 3; n <= 9; n++) {
            assertThat(TrusteeRules.threshold(n)).isLessThan(n).isGreaterThanOrEqualTo(2);
        }
    }

    @Test
    void fewerThanThreeTrusteesAreBlocked() {
        for (int n : new int[]{0, 1, 2}) {
            assertThatThrownBy(() -> TrusteeRules.threshold(n)).isInstanceOf(DomainException.class)
                .hasFieldOrPropertyWithValue("code", "NOT_ENOUGH_TRUSTEES");
        }
    }

    @Test
    void candidatesAreExcludedAndTheChairIssuesTheCredentials() {
        TrusteeRules.Appointment appointment = TrusteeRules.appoint(List.of(seat(1, true, false, false),
            seat(2, false, true, false), seat(3, false, false, false), seat(4, false, false, true),
            seat(5, false, false, false)));

        assertThat(appointment.trustees()).containsExactly(1L, 2L, 3L);
        assertThat(appointment.excluded()).containsExactly(4L);
        assertThat(appointment.credentialAuthority()).isEqualTo(1);
        assertThat(appointment.threshold()).isEqualTo(2);
    }

    @Test
    void aFiveMemberCommissionGivesThreeTrusteesWithTheIssuerAmongThem() {
        TrusteeRules.Appointment appointment = TrusteeRules.appoint(List.of(seat(1, false, false, false),
            seat(2, false, false, false), seat(3, false, false, false), seat(4, false, true, false),
            seat(5, true, false, false)));

        assertThat(appointment.trustees()).containsExactly(1L, 4L, 5L);
        assertThat(appointment.credentialAuthority()).isEqualTo(5);
        assertThat(appointment.threshold()).isEqualTo(TrusteeRules.THRESHOLD);
    }

    @Test
    void theViceChairIssuesTheCredentialsWhenTheChairStands() {
        TrusteeRules.Appointment appointment = TrusteeRules.appoint(List.of(seat(1, true, false, true),
            seat(2, false, true, false), seat(3, false, false, false), seat(4, false, false, false)));

        assertThat(appointment.trustees()).containsExactly(2L, 3L, 4L);
        assertThat(appointment.credentialAuthority()).isEqualTo(2);
        assertThat(appointment.excluded()).containsExactly(1L);
        assertThat(appointment.threshold()).isEqualTo(2);
    }

    @Test
    void appointmentFailsWithoutEnoughMembersOrWithoutAPresidiumIssuer() {
        assertThatThrownBy(() -> TrusteeRules.appoint(List.of(seat(1, true, false, false), seat(2, false, true, false),
            seat(3, false, false, true)))).hasFieldOrPropertyWithValue("code", "NOT_ENOUGH_TRUSTEES");
        assertThatThrownBy(() -> TrusteeRules.appoint(List.of(seat(1, true, false, true), seat(2, false, true, true),
            seat(3, false, false, false), seat(4, false, false, false), seat(5, false, false, false))))
            .hasFieldOrPropertyWithValue("code", "CREDENTIAL_AUTHORITY_UNAVAILABLE");
    }
}
