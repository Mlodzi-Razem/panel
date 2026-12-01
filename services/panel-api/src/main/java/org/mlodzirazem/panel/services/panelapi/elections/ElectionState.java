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

import java.util.EnumSet;
import java.util.Set;

public enum ElectionState {
    DRAFT,
    NOMINATIONS_OPEN,
    VERIFICATION,
    READY,
    VOTING,
    VOTING_CLOSED,
    RESULT_PUBLISHED,
    CANCELLED;

    public Set<ElectionState> next() {
        return switch (this) {
            case DRAFT -> EnumSet.of(NOMINATIONS_OPEN, CANCELLED);
            case NOMINATIONS_OPEN -> EnumSet.of(VERIFICATION, CANCELLED);
            case VERIFICATION -> EnumSet.of(READY, CANCELLED);
            case READY -> EnumSet.of(VOTING, CANCELLED);
            case VOTING -> EnumSet.of(VOTING_CLOSED);
            case VOTING_CLOSED -> EnumSet.of(RESULT_PUBLISHED);
            case RESULT_PUBLISHED, CANCELLED -> EnumSet.noneOf(ElectionState.class);
        };
    }

    public boolean canMoveTo(ElectionState target) {
        return next().contains(target);
    }

    public boolean isTerminal() {
        return next().isEmpty();
    }

    public boolean allowsTrusteeChanges() {
        return this == DRAFT || this == NOMINATIONS_OPEN || this == VERIFICATION;
    }

    public boolean allowsScheduleChanges() {
        return this == DRAFT || this == NOMINATIONS_OPEN || this == VERIFICATION || this == READY;
    }

    public static Set<ElectionState> manual() {
        return EnumSet.of(NOMINATIONS_OPEN, VERIFICATION, READY, CANCELLED);
    }
}
