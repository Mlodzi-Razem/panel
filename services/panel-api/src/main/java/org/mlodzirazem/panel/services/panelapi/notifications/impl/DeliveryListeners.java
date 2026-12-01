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

import lombok.RequiredArgsConstructor;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationCreated;
import org.mlodzirazem.panel.services.panelapi.notifications.OrganPostCreated;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import lombok.extern.slf4j.Slf4j;

/**
 * The first attempt of an outward delivery runs from the Modulith event registry: the event is stored with the
 * transaction that wrote the notification, handled after commit (asynchronously) and replayed after a restart. The
 * sweeps below pick up what is waiting (retries after a failure, Chat held back by the quiet hours) and send the digest.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class DeliveryListeners {
    private final DeliveryDispatcher dispatcher;

    @ApplicationModuleListener
    void on(NotificationCreated event) {
        dispatcher.dispatchNotification(event.notificationId());
    }

    @ApplicationModuleListener
    void on(OrganPostCreated event) {
        dispatcher.dispatchOrganPost(event.postId());
    }

    @Scheduled(cron = "0 * * * * *", zone = "Europe/Warsaw")
    void sweep() {
        try {
            dispatcher.dispatchDue();
            dispatcher.dispatchDueOrganPosts();
            dispatcher.sendDigests();
        } catch (RuntimeException e) {
            log.warn("notification delivery sweep failed: {}", e.getClass().getSimpleName());
        }
    }
}
