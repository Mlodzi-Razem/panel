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

package org.mlodzirazem.panel.services.panelapi.notifications.impl;

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationProperties;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class DeliverySchedulingTest {
    private static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");

    private final DeliveryDispatcher dispatcher = new DeliveryDispatcher(null, null, null,
        new NotificationProperties(null, null, false,
            new NotificationProperties.Chat(true, LocalTime.of(22, 0), LocalTime.of(7, 0), null, null), null, null),
        Clock.systemUTC(), null);

    @Test
    void chatIsSilentOverNightAndTheWindowCrossesMidnight() {
        assertThat(dispatcher.inQuietHours(LocalTime.of(21, 59))).isFalse();
        assertThat(dispatcher.inQuietHours(LocalTime.of(22, 0))).isTrue();
        assertThat(dispatcher.inQuietHours(LocalTime.of(23, 30))).isTrue();
        assertThat(dispatcher.inQuietHours(LocalTime.of(0, 0))).isTrue();
        assertThat(dispatcher.inQuietHours(LocalTime.of(6, 59))).isTrue();
        assertThat(dispatcher.inQuietHours(LocalTime.of(7, 0))).isFalse();
        assertThat(dispatcher.inQuietHours(LocalTime.of(12, 0))).isFalse();
    }

    @Test
    void aWaitingMessageGoesOutWhenTheQuietHoursEnd() {
        ZonedDateTime evening = ZonedDateTime.of(2026, 12, 1, 23, 15, 0, 0, WARSAW);
        ZonedDateTime night = ZonedDateTime.of(2026, 12, 2, 3, 0, 0, 0, WARSAW);

        assertThat(dispatcher.endOfQuietHours(evening)).isEqualTo(ZonedDateTime.of(2026, 12, 2, 7, 0, 0, 0, WARSAW));
        assertThat(dispatcher.endOfQuietHours(night)).isEqualTo(ZonedDateTime.of(2026, 12, 2, 7, 0, 0, 0, WARSAW));
    }

    @Test
    void theBackoffGrowsAndIsCapped() {
        assertThat(NotificationProperties.backoff(1)).isEqualTo(Duration.ofMinutes(1));
        assertThat(NotificationProperties.backoff(2)).isEqualTo(Duration.ofMinutes(2));
        assertThat(NotificationProperties.backoff(4)).isEqualTo(Duration.ofMinutes(8));
        assertThat(NotificationProperties.backoff(30)).isEqualTo(Duration.ofHours(1));
    }
}
