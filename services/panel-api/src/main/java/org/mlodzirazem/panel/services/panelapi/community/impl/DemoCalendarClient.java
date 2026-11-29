/*
 * Copyright (C) 2025 Stowarzyszenie Młodzi Razem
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

package org.mlodzirazem.panel.services.panelapi.community.impl;

import org.mlodzirazem.panel.services.panelapi.community.CalendarClient;
import org.mlodzirazem.panel.services.panelapi.community.CalendarEvent;
import org.mlodzirazem.panel.services.panelapi.community.ChatMode;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/** Made-up events for development. */
final class DemoCalendarClient implements CalendarClient {
    private final Clock clock;

    DemoCalendarClient(Clock clock) {
        this.clock = clock;
    }

    @Override
    public ChatMode mode() {
        return ChatMode.DEMO;
    }

    @Override
    public List<CalendarEvent> upcoming(Instant from, int limit) {
        Instant day1 = clock.instant().plus(Duration.ofDays(2)).truncatedTo(java.time.temporal.ChronoUnit.HOURS);
        LocalDate zjazd = LocalDate.now(clock.withZone(ZoneId.of("Europe/Warsaw"))).plusDays(20);

        return List.of(
            new CalendarEvent("demo-1", "Spotkanie otwarte Zarządu Krajowego (online)", day1.plus(Duration.ofHours(1)),
                day1.plus(Duration.ofHours(2)), null, null, "Google Meet", null),
            new CalendarEvent("demo-2", "Szkolenie dla nowych osób członkowskich", day1.plus(Duration.ofDays(5)),
                day1.plus(Duration.ofDays(5)).plus(Duration.ofHours(2)), null, null, "Warszawa", null),
            new CalendarEvent("demo-3", "Jesienny zjazd", null, null, zjazd, zjazd.plusDays(2), "Łódź", null))
            .stream().limit(limit).toList();
    }
}
