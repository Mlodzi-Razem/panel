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

package org.mlodzirazem.panel.services.panelapi.finance.ksef;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

/** Exists only when {@code panel.finance.ksef.sync-enabled=true}; off by default. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "panel.finance.ksef.sync-enabled", havingValue = "true")
class KsefSyncScheduler {
    private final KsefSyncService sync;
    private final KsefProperties properties;
    private final Clock clock;

    @Scheduled(cron = "${panel.finance.ksef.sync-cron:0 30 3 * * *}", zone = "UTC")
    void run() {
        LocalDate today = LocalDate.now(clock);
        KsefSyncService.Result result = sync.sync(today.minusDays(properties.syncLookbackDays()), today);

        log.info("KSeF sync: listed={} created={} skipped={} rejected={}", result.listed(), result.created(),
            result.skipped(), result.rejected());
    }
}
