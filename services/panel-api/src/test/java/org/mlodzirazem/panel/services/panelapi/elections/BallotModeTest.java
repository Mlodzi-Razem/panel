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

import static org.assertj.core.api.Assertions.assertThat;

class BallotModeTest {
    @Test
    void theBallotIsAcceptanceWhenTheCandidatesDoNotExceedTheSeats() {
        assertThat(BallotMode.forCandidates(1, 3)).isEqualTo(BallotMode.ACCEPTANCE);
        assertThat(BallotMode.forCandidates(3, 3)).isEqualTo(BallotMode.ACCEPTANCE);
    }

    @Test
    void theBallotIsPluralityWhenThereAreMoreCandidatesThanSeats() {
        assertThat(BallotMode.forCandidates(4, 3)).isEqualTo(BallotMode.PLURALITY);
    }

    @Test
    void aCandidateIsAcceptedOnlyWithMoreForThanAgainstAndAbstentionsDoNotCount() {
        assertThat(new AcceptanceVotes(5, 4, 100).accepted()).isTrue();
        assertThat(new AcceptanceVotes(5, 5, 0).accepted()).isFalse();
        assertThat(new AcceptanceVotes(2, 9, 0).margin()).isZero();
        assertThat(new AcceptanceVotes(9, 2, 5).margin()).isEqualTo(7);
    }
}
