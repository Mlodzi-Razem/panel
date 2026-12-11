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
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ElectionPlanningTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);

    @Test
    void anOrderNeedsAtLeast31DaysBeforeTheEndOfTheTerm() {
        assertThatCode(() -> ElectionPlanning.requireTimelyOrder(ElectionKind.BODY, TODAY.plusDays(31), TODAY))
            .doesNotThrowAnyException();
        assertThatThrownBy(() -> ElectionPlanning.requireTimelyOrder(ElectionKind.BODY, TODAY.plusDays(30), TODAY))
            .isInstanceOf(DomainException.class).hasFieldOrPropertyWithValue("code", "ORDER_TOO_LATE");
        assertThatCode(() -> ElectionPlanning.requireTimelyOrder(ElectionKind.BODY, TODAY.minusDays(10), TODAY))
            .doesNotThrowAnyException();
        assertThatCode(() -> ElectionPlanning.requireTimelyOrder(ElectionKind.BODY, null, TODAY))
            .doesNotThrowAnyException();
    }

    @Test
    void noSupplementaryElectionInTheLast62DaysOfTheTerm() {
        assertThatCode(() -> ElectionPlanning.requireTimelyOrder(ElectionKind.SUPPLEMENTARY, TODAY.plusDays(63), TODAY))
            .doesNotThrowAnyException();
        assertThatThrownBy(() -> ElectionPlanning.requireTimelyOrder(ElectionKind.SUPPLEMENTARY, TODAY.plusDays(62),
            TODAY)).isInstanceOf(DomainException.class).hasFieldOrPropertyWithValue("code", "TOO_CLOSE_TO_TERM_END");
    }

    @Test
    void theTimelineDerivesSilenceDeadlinesAndAppeals() {
        Instant now = Instant.parse("2026-12-05T10:00:00Z");
        ElectionSchedule schedule = new ElectionSchedule(now, now.plus(5, ChronoUnit.DAYS), now.plus(8, ChronoUnit.DAYS),
            now.plus(10, ChronoUnit.DAYS), now.plus(17, ChronoUnit.DAYS), now.plus(17, ChronoUnit.DAYS).plus(2, ChronoUnit.HOURS));

        ElectionPlanning.Timeline timeline = ElectionPlanning.timeline(schedule);

        assertThat(timeline.silenceFrom()).isEqualTo(now.plus(10, ChronoUnit.DAYS).minus(24, ChronoUnit.HOURS));
        assertThat(timeline.silenceUntil()).isEqualTo(schedule.votingCloseAt());
        assertThat(timeline.resultDeadline()).isEqualTo(schedule.votingCloseAt().plus(24, ChronoUnit.HOURS));
        assertThat(timeline.appealsUntil()).isEqualTo(schedule.resultsAnnouncementAt().plus(48, ChronoUnit.HOURS));
        assertThat(timeline.rulingUntil()).isEqualTo(timeline.appealsUntil().plus(7, ChronoUnit.DAYS));
        assertThat(ElectionPlanning.announcementLate(schedule)).isFalse();
        assertThat(ElectionPlanning.announcementLate(new ElectionSchedule(null, null, null, null,
            schedule.votingCloseAt(), schedule.votingCloseAt().plus(25, ChronoUnit.HOURS)))).isTrue();
    }
    @Test
    void explicitCampaignEndRequiresTwentyFourRealHoursOfSilence() {
        Instant vote = Instant.parse("2027-03-28T10:00:00Z");
        Instant campaign = vote.minus(24, ChronoUnit.HOURS);
        ElectionSchedule valid = new ElectionSchedule(vote.minus(10, ChronoUnit.DAYS),
            vote.minus(4, ChronoUnit.DAYS), vote.minus(2, ChronoUnit.DAYS), vote,
            vote.plus(1, ChronoUnit.DAYS), vote.plus(2, ChronoUnit.DAYS), campaign);
        assertThatCode(valid::validate).doesNotThrowAnyException();
        assertThat(ElectionPlanning.timeline(valid).silenceFrom()).isEqualTo(campaign);
        assertThat(ElectionPlanning.timeline(valid).silenceUntil()).isEqualTo(valid.votingCloseAt());
        ElectionSchedule invalid = new ElectionSchedule(valid.nominationsOpenAt(), valid.nominationsCloseAt(),
            valid.verificationDeadlineAt(), vote, valid.votingCloseAt(), valid.resultsAnnouncementAt(), campaign.plusSeconds(1));
        assertThatThrownBy(invalid::validate).isInstanceOf(DomainException.class)
            .hasFieldOrPropertyWithValue("code", "CAMPAIGN_ORDER_INVALID");
    }
    @Test
    void announcementModeAndQuarterHours() {
        Instant vote=Instant.parse("2026-12-16T17:00:00Z");
        ElectionSchedule s=ElectionSchedule.simplified(null,vote.minus(3,ChronoUnit.DAYS),
            vote.minus(24,ChronoUnit.HOURS),vote,vote.plus(24,ChronoUnit.HOURS),true);
        assertThat(s.complete()).isTrue();
        assertThatCode(s::validate).doesNotThrowAnyException();
        assertThatCode(s::validateQuarterHours).doesNotThrowAnyException();
        assertThat(s.verificationDeadlineAt()).isEqualTo(s.campaignEndAt());
        assertThat(s.resultsAnnouncementAt()).isEqualTo(s.votingCloseAt().plus(24,ChronoUnit.HOURS));
        assertThat(ElectionPlanning.timeline(s,null).appealsUntil()).isNull();
        ElectionSchedule bad=ElectionSchedule.simplified(null,s.nominationsCloseAt(),s.campaignEndAt(),vote.plusSeconds(60),s.votingCloseAt(),true);
        assertThatThrownBy(bad::validateQuarterHours).isInstanceOf(DomainException.class);
    }
    @Test
    void endOfDayCampaignIsAllowedButShortSilenceIsNot() {
        Instant campaign=Instant.parse("2026-12-13T22:59:00Z"); // 23:59 Warsaw
        Instant close=Instant.parse("2026-12-10T21:00:00Z");
        Instant vote=Instant.parse("2026-12-15T07:00:00Z");
        ElectionSchedule valid=ElectionSchedule.simplified(null,close,campaign,vote,vote.plus(24,ChronoUnit.HOURS),true);
        assertThatCode(valid::validateQuarterHours).doesNotThrowAnyException();
        assertThatCode(valid::validate).doesNotThrowAnyException();
        ElectionSchedule shortGap=ElectionSchedule.simplified(null,close,campaign,vote.minus(24,ChronoUnit.HOURS),vote,true);
        assertThatThrownBy(shortGap::validate).isInstanceOf(DomainException.class);
        ElectionSchedule badMinute=ElectionSchedule.simplified(null,close,campaign.minusSeconds(60),vote,vote.plus(24,ChronoUnit.HOURS),true);
        assertThatThrownBy(badMinute::validateQuarterHours).isInstanceOf(DomainException.class);
    }
    @Test
    void endOfDayAllowedForEveryEditableScheduleField() {
        Instant open = Instant.parse("2026-12-09T22:59:00Z");
        Instant close = open.plus(1, ChronoUnit.DAYS);
        Instant campaign = close.plus(3, ChronoUnit.DAYS);
        Instant vote = campaign.plus(1, ChronoUnit.DAYS);
        Instant end = vote.plus(1, ChronoUnit.DAYS);
        ElectionSchedule s = ElectionSchedule.simplified(open, close, campaign, vote, end, false);
        assertThatCode(s::validateQuarterHours).doesNotThrowAnyException();
        assertThatCode(s::validate).doesNotThrowAnyException();
        assertThatThrownBy(ElectionSchedule.simplified(open, close.minus(1, ChronoUnit.HOURS), campaign, vote, end, false)::validateQuarterHours)
            .isInstanceOf(DomainException.class);
        assertThatThrownBy(ElectionSchedule.simplified(open, close, campaign, vote, end.plusSeconds(1), false)::validateQuarterHours)
            .isInstanceOf(DomainException.class);
    }
}
