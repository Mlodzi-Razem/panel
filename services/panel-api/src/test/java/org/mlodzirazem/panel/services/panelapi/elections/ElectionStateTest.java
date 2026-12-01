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

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ElectionStateTest {
    @Test
    void theHappyPathRunsInOrder() {
        assertThat(ElectionState.DRAFT.canMoveTo(ElectionState.NOMINATIONS_OPEN)).isTrue();
        assertThat(ElectionState.NOMINATIONS_OPEN.canMoveTo(ElectionState.VERIFICATION)).isTrue();
        assertThat(ElectionState.VERIFICATION.canMoveTo(ElectionState.READY)).isTrue();
        assertThat(ElectionState.READY.canMoveTo(ElectionState.VOTING)).isTrue();
        assertThat(ElectionState.VOTING.canMoveTo(ElectionState.VOTING_CLOSED)).isTrue();
        assertThat(ElectionState.VOTING_CLOSED.canMoveTo(ElectionState.RESULT_PUBLISHED)).isTrue();
    }

    @Test
    void stepsCannotBeSkippedOrReversed() {
        assertThat(ElectionState.DRAFT.canMoveTo(ElectionState.VERIFICATION)).isFalse();
        assertThat(ElectionState.DRAFT.canMoveTo(ElectionState.READY)).isFalse();
        assertThat(ElectionState.NOMINATIONS_OPEN.canMoveTo(ElectionState.DRAFT)).isFalse();
        assertThat(ElectionState.READY.canMoveTo(ElectionState.VERIFICATION)).isFalse();
        assertThat(ElectionState.VOTING.canMoveTo(ElectionState.CANCELLED)).isFalse();
    }

    @Test
    void terminalStatesGoNowhere() {
        assertThat(ElectionState.RESULT_PUBLISHED.isTerminal()).isTrue();
        assertThat(ElectionState.CANCELLED.isTerminal()).isTrue();
        assertThat(ElectionState.DRAFT.isTerminal()).isFalse();
    }

    @Test
    void onlyThePreparationStepsAreAvailableByHand() {
        assertThat(ElectionState.manual()).containsExactlyInAnyOrder(ElectionState.NOMINATIONS_OPEN,
            ElectionState.VERIFICATION, ElectionState.READY, ElectionState.CANCELLED);
    }

    @Test
    void trusteesAreFrozenOnceTheElectionIsReady() {
        assertThat(ElectionState.VERIFICATION.allowsTrusteeChanges()).isTrue();
        assertThat(ElectionState.READY.allowsTrusteeChanges()).isFalse();
        assertThat(ElectionState.READY.allowsScheduleChanges()).isTrue();
        assertThat(ElectionState.VOTING.allowsScheduleChanges()).isFalse();
    }

    @Test
    void theScheduleMustRunInOrder() {
        Instant t = Instant.parse("2026-12-01T10:00:00Z");

        assertThatCode(() -> new ElectionSchedule(t, t.plusSeconds(1), t.plusSeconds(1), t.plusSeconds(2),
            t.plusSeconds(3), t.plusSeconds(3)).validate()).doesNotThrowAnyException();
        assertThatCode(() -> ElectionSchedule.empty().validate()).doesNotThrowAnyException();

        assertThatThrownBy(() -> new ElectionSchedule(t, t, null, null, null, null).validate())
            .isInstanceOf(DomainException.class)
            .hasFieldOrPropertyWithValue("code", "SCHEDULE_ORDER_INVALID");
        assertThatThrownBy(() -> new ElectionSchedule(t, t.plusSeconds(5), t.plusSeconds(3), null, null, null).validate())
            .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new ElectionSchedule(null, null, null, t, t, null).validate())
            .isInstanceOf(DomainException.class);
        assertThat(new ElectionSchedule(t, t, t, t, t, t).complete()).isTrue();
        assertThat(ElectionSchedule.empty().complete()).isFalse();
    }
}
