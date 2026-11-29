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

package org.mlodzirazem.panel.services.panelapi.community;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.community.TChatMessageRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

/** Nightly purge of archived messages older than panel.community.archive-retention-days (0 = keep without limit). */
@Slf4j
@Component
@RequiredArgsConstructor
class ArchiveRetentionJob {
    private final CommunityProperties properties;
    private final TChatMessageRepository messages;
    private final Clock clock;

    @Scheduled(cron = "0 30 3 * * *")
    @Transactional
    void purge() {
        purgeNow();
    }

    @Transactional
    long purgeNow() {
        if (properties.archiveRetentionDays() <= 0) {
            return 0;
        }

        long deleted = messages.deleteByCreatedAtBefore(
            ZonedDateTime.now(clock).withZoneSameInstant(ZoneOffset.UTC).minusDays(properties.archiveRetentionDays()));
        log.info("Community archive retention: {} messages purged", deleted);

        return deleted;
    }
}
