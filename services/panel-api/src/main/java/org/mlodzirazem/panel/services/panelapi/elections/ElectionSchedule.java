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

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public record ElectionSchedule(
    @Nullable Instant nominationsOpenAt,
    @Nullable Instant nominationsCloseAt,
    @Nullable Instant verificationDeadlineAt,
    @Nullable Instant votingOpenAt,
    @Nullable Instant votingCloseAt,
    @Nullable Instant resultsAnnouncementAt
) {
    public static ElectionSchedule empty() {
        return new ElectionSchedule(null, null, null, null, null, null);
    }

    public boolean complete() {
        return nominationsOpenAt != null && nominationsCloseAt != null && verificationDeadlineAt != null
            && votingOpenAt != null && votingCloseAt != null && resultsAnnouncementAt != null;
    }

    public void validate() {
        List<Instant> values = new ArrayList<>();
        List<Integer> slots = new ArrayList<>();
        Instant[] all = {nominationsOpenAt, nominationsCloseAt, verificationDeadlineAt, votingOpenAt, votingCloseAt,
            resultsAnnouncementAt};

        for (int i = 0; i < all.length; i++) {
            if (all[i] != null) {
                values.add(all[i]);
                slots.add(i);
            }
        }

        for (int i = 1; i < values.size(); i++) {
            boolean strict = (slots.get(i - 1) == 0 && slots.get(i) == 1) || (slots.get(i - 1) == 3 && slots.get(i) == 4);
            int order = values.get(i - 1).compareTo(values.get(i));

            if (order > 0 || (strict && order == 0)) {
                throw new RuleViolationException("SCHEDULE_ORDER_INVALID",
                    "The schedule must run: nominations open, nominations close, verification deadline, voting open,"
                        + " voting close, results announcement");
            }
        }
    }
}
