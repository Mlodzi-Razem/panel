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

package org.mlodzirazem.panel.services.panelapi.elections.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionBeleniosService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "panel.elections.belenios.enabled", havingValue = "true")
class ElectionSyncJob {
    private final ElectionBeleniosService belenios;

    @Scheduled(fixedDelayString = "${panel.elections.belenios.sync-delay-ms:60000}",
        initialDelayString = "${panel.elections.belenios.sync-delay-ms:60000}")
    void sync() {
        try {
            belenios.syncOpenElections();
        } catch (RuntimeException e) {
            log.warn("Election synchronisation failed: {}", e.getClass().getSimpleName());
        }
    }
}
