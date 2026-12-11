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

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

public final class ElectionPlanning {
    public static final int ORDER_LEAD_DAYS = 31;
    public static final int SUPPLEMENTARY_BLACKOUT_DAYS = 62;
    public static final Duration SILENCE = Duration.ofHours(24);
    public static final Duration RESULT_DEADLINE = Duration.ofHours(24);
    public static final Duration APPEAL_WINDOW = Duration.ofHours(48);
    public static final Duration RULING_WINDOW = Duration.ofDays(7);

    private ElectionPlanning() {
    }

    public record Timeline(
        @Nullable Instant silenceFrom,
        @Nullable Instant silenceUntil,
        @Nullable Instant resultDeadline,
        @Nullable Instant appealsUntil,
        @Nullable Instant rulingUntil
    ) {
    }

    public static Timeline timeline(ElectionSchedule schedule) {
        return timeline(schedule, schedule.resultsAnnouncementAt());
    }

    public static Timeline timeline(ElectionSchedule schedule, @Nullable Instant announced) {
        Instant close = schedule.votingCloseAt();
        Instant appeals = announced == null ? null : announced.plus(APPEAL_WINDOW);

        return new Timeline(
            schedule.silenceFrom(),
            close,
            close == null ? null : close.plus(RESULT_DEADLINE),
            appeals,
            appeals == null ? null : appeals.plus(RULING_WINDOW));
    }

    public static boolean announcementLate(ElectionSchedule schedule) {
        Instant close = schedule.votingCloseAt();
        Instant announced = schedule.resultsAnnouncementAt();

        return close != null && announced != null && announced.isAfter(close.plus(RESULT_DEADLINE));
    }

    public static void requireTimelyOrder(ElectionKind kind, @Nullable LocalDate termEnd, LocalDate orderDate) {
        if (termEnd == null) {
            return;
        }

        long days = ChronoUnit.DAYS.between(orderDate, termEnd);

        if (kind == ElectionKind.SUPPLEMENTARY) {
            if (days <= SUPPLEMENTARY_BLACKOUT_DAYS) {
                throw new RuleViolationException("TOO_CLOSE_TO_TERM_END",
                    "No supplementary election is held in the last " + SUPPLEMENTARY_BLACKOUT_DAYS
                        + " days of the term");
            }

            return;
        }

        if (days >= 0 && days < ORDER_LEAD_DAYS) {
            throw new RuleViolationException("ORDER_TOO_LATE",
                "The election has to be ordered at least " + ORDER_LEAD_DAYS + " days before the end of the term");
        }
    }

    public static LocalDate dateOf(Instant instant) {
        return instant.atZone(ZoneOffset.UTC).toLocalDate();
    }
}
