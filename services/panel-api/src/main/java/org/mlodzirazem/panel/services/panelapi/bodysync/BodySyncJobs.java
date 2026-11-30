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

package org.mlodzirazem.panel.services.panelapi.bodysync;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Retries of failed organ synchronisations and the nightly full reconciliation. */
@Slf4j
@Component
@RequiredArgsConstructor
class BodySyncJobs {
    private final BodySyncService sync;

    @Scheduled(fixedDelayString = "${panel.bodysync.retry-delay-ms:60000}", initialDelayString = "${panel.bodysync.retry-delay-ms:60000}")
    void retry() {
        try {
            sync.retryDue();
        } catch (RuntimeException e) {
            log.warn("Organ synchronisation retry failed: {}", e.getClass().getSimpleName());
        }
    }

    @Scheduled(cron = "${panel.bodysync.reconcile-cron:0 30 1 * * *}", zone = "UTC")
    void nightly() {
        try {
            sync.reconcileAll();
        } catch (RuntimeException e) {
            log.warn("Nightly organ reconciliation failed: {}", e.getClass().getSimpleName());
        }
    }
}
