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

package org.mlodzirazem.panel.services.panelapi.accounts.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mlodzirazem.panel.services.panelapi.accounts.WorkspaceAccountService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
class WorkspaceAccountJob {
    private final WorkspaceAccountService accounts;

    @Scheduled(
        fixedDelayString = "${panel.google.provisioning.job-interval:PT10M}",
        initialDelayString = "${panel.google.provisioning.job-interval:PT10M}"
    )
    void run() {
        try {
            int processed = accounts.retryDue();

            if (processed > 0) {
                log.info("workspace accounts retried: {}", processed);
            }
        } catch (RuntimeException e) {
            log.warn("workspace accounts retry run failed: {}", e.getClass().getSimpleName());
        }
    }
}
