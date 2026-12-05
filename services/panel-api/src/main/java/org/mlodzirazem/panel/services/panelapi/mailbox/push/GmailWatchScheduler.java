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

package org.mlodzirazem.panel.services.panelapi.mailbox.push;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleAccess;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleGrantConnected;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleScopes;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleUserTokens;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "panel.mailbox.push.enabled", havingValue = "true")
public class GmailWatchScheduler {
    private static final Duration RENEW_BEFORE_EXPIRY = Duration.ofHours(24);

    private final GoogleUserTokens tokens;
    private final GmailWatchClient gmail;
    private final MailboxSyncStateRepository states;
    private final MailboxPushProperties properties;

    @EventListener(ApplicationReadyEvent.class)
    public void atStartup() {
        renewAll();
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onGrantConnected(GoogleGrantConnected event) {
        renew(event.memberId());
    }

    @Scheduled(cron = "0 17 3 * * *", zone = "Europe/Warsaw")
    public void daily() {
        renewAll();
    }

    void renewAll() {
        for (long memberId : tokens.connectedMembers(GoogleScopes.GMAIL_MODIFY)) {
            renew(memberId);
        }
    }

    void renew(long memberId) {
        Instant now = Instant.now();
        Optional<MailboxSyncState> state = states.find(memberId);

        if (state.isPresent() && state.get().watchExpiration() != null
            && state.get().watchExpiration().isAfter(now.plus(RENEW_BEFORE_EXPIRY))) {
            return;
        }

        Optional<GoogleAccess> access = tokens.access(memberId, Set.of(GoogleScopes.GMAIL_MODIFY));

        if (access.isEmpty()) {
            return;
        }

        try {
            GmailWatchClient.WatchResult result = gmail.watch(access.get().accessToken(), properties.topic());

            states.saveWatch(memberId, result.historyId(), result.expiration());

            log.info("Mailbox watch renewed: member={} expiration={}", memberId, result.expiration());
        } catch (RuntimeException e) {
            log.warn("Mailbox watch failed: member={} error={}", memberId, e.getClass().getSimpleName());
        }
    }
}
