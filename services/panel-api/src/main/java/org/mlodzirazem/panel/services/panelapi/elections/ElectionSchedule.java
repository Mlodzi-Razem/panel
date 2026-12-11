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
    @Nullable Instant resultsAnnouncementAt,
    @Nullable Instant campaignEndAt,
    boolean nominationsOnAnnouncement
) {
    public ElectionSchedule(@Nullable Instant nominationsOpenAt, @Nullable Instant nominationsCloseAt,
                            @Nullable Instant verificationDeadlineAt, @Nullable Instant votingOpenAt,
                            @Nullable Instant votingCloseAt, @Nullable Instant resultsAnnouncementAt) {
        this(nominationsOpenAt, nominationsCloseAt, verificationDeadlineAt, votingOpenAt, votingCloseAt,
            resultsAnnouncementAt, null);
    }

    public ElectionSchedule(@Nullable Instant nominationsOpenAt, @Nullable Instant nominationsCloseAt,
                            @Nullable Instant verificationDeadlineAt, @Nullable Instant votingOpenAt,
                            @Nullable Instant votingCloseAt, @Nullable Instant resultsAnnouncementAt,
                            @Nullable Instant campaignEndAt) {
        this(nominationsOpenAt, nominationsCloseAt, verificationDeadlineAt, votingOpenAt, votingCloseAt,
            resultsAnnouncementAt, campaignEndAt, false);
    }

    /** Simplified form: internal deadlines are derived, not additional user inputs. */
    public static ElectionSchedule simplified(@Nullable Instant open, @Nullable Instant close,
            @Nullable Instant campaign, @Nullable Instant voteOpen, @Nullable Instant voteClose, boolean onAnnouncement) {
        return new ElectionSchedule(open, close, campaign, voteOpen, voteClose,
            voteClose == null ? null : voteClose.plus(ElectionPlanning.RESULT_DEADLINE), campaign, onAnnouncement);
    }

    public void validateQuarterHours() {
        Instant[] times = {nominationsOnAnnouncement ? null : nominationsOpenAt, nominationsCloseAt,
            campaignEndAt, votingOpenAt, votingCloseAt};
        for (Instant time : times) {
            if (time == null) continue;
            var local = time.atZone(java.time.ZoneId.of("Europe/Warsaw"));
            boolean validMinute = local.getMinute() % 15 == 0
                || (local.getHour() == 23 && local.getMinute() == 59);
            if (!validMinute || local.getSecond() != 0 || local.getNano() != 0)
                throw new RuleViolationException("QUARTER_HOUR_REQUIRED", "Wybierz godzinę co 15 minut lub 23:59.");
        }
    }

    public @Nullable Instant silenceFrom() {
        return campaignEndAt != null ? campaignEndAt : votingOpenAt == null ? null : votingOpenAt.minus(ElectionPlanning.SILENCE);
    }

    public static ElectionSchedule empty() {
        return new ElectionSchedule(null, null, null, null, null, null);
    }

    public boolean complete() {
        return (nominationsOpenAt != null || nominationsOnAnnouncement) && nominationsCloseAt != null && verificationDeadlineAt != null
            && votingOpenAt != null && votingCloseAt != null && resultsAnnouncementAt != null;
    }

    public void validate() {
        if (nominationsOnAnnouncement && nominationsOpenAt == null && (nominationsCloseAt == null || campaignEndAt == null))
            throw new RuleViolationException("SCHEDULE_INCOMPLETE", "Uzupełnij harmonogram wyborów.");
        if (campaignEndAt != null && (nominationsCloseAt == null || votingOpenAt == null
            || campaignEndAt.isBefore(nominationsCloseAt)
            || (verificationDeadlineAt != null && campaignEndAt.isBefore(verificationDeadlineAt))
            || campaignEndAt.isAfter(votingOpenAt.minus(ElectionPlanning.SILENCE)))) {
            throw new RuleViolationException("CAMPAIGN_ORDER_INVALID", "Kampania musi zakończyć się po weryfikacji i co najmniej 24 godziny przed głosowaniem.");
        }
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
