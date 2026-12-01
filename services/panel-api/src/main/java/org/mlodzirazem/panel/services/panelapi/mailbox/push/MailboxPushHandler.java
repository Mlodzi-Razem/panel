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
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleScopes;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleUserTokens;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "panel.mailbox.push.enabled", havingValue = "true")
public class MailboxPushHandler {
    private final GoogleUserTokens tokens;
    private final GmailWatchClient gmail;
    private final MailboxSyncStateRepository states;
    private final MailboxMembers members;
    private final ApplicationEventPublisher events;

    public void handle(PushNotification notification) {
        Optional<Long> memberId = members.byMailAddress(notification.emailAddress());

        if (memberId.isEmpty()) {
            log.info("Mailbox push skipped: no member for the mailbox");
            return;
        }

        Optional<GoogleAccess> access = tokens.access(memberId.get(), Set.of(GoogleScopes.GMAIL_MODIFY));

        if (access.isEmpty()) {
            log.info("Mailbox push skipped: no active grant member={}", memberId.get());
            return;
        }

        int unread = gmail.inboxUnread(access.get().accessToken());

        states.saveNotification(memberId.get(), notification.historyId(), Instant.now(), unread);
        events.publishEvent(new MailboxChanged(memberId.get(), unread));

        log.info("Mailbox push processed: member={} unread={}", memberId.get(), unread);
    }
}
