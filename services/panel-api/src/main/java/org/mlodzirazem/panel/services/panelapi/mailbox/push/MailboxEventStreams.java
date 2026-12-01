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
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
@RequiredArgsConstructor
public class MailboxEventStreams {
    static final Duration TIMEOUT = Duration.ofMinutes(30);

    private static final String UNREAD = "unread";

    private final MailboxSyncStateRepository states;
    private final Map<Long, Set<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public SseEmitter subscribe(long memberId) {
        SseEmitter emitter = new SseEmitter(TIMEOUT.toMillis());

        emitters.computeIfAbsent(memberId, id -> ConcurrentHashMap.newKeySet()).add(emitter);
        emitter.onCompletion(() -> remove(memberId, emitter));
        emitter.onTimeout(() -> remove(memberId, emitter));
        emitter.onError(error -> remove(memberId, emitter));

        int inbox = states.find(memberId).map(MailboxSyncState::unreadInbox).orElse(0);

        deliver(memberId, emitter, target -> target.send(unread(inbox)));

        return emitter;
    }

    @EventListener
    public void on(MailboxChanged event) {
        Set<SseEmitter> targets = emitters.get(event.memberId());

        if (targets == null) {
            return;
        }

        targets.forEach(emitter -> deliver(event.memberId(), emitter, target -> target.send(unread(event.unreadInbox()))));
    }

    @Scheduled(fixedRate = 25_000)
    public void ping() {
        emitters.forEach((memberId, targets) -> targets.forEach(
            emitter -> deliver(memberId, emitter, target -> target.send(SseEmitter.event().comment("ping")))));
    }

    private void remove(long memberId, SseEmitter emitter) {
        emitters.computeIfPresent(memberId, (id, targets) -> {
            targets.remove(emitter);

            return targets.isEmpty() ? null : targets;
        });
    }

    private void deliver(long memberId, SseEmitter emitter, Delivery delivery) {
        try {
            synchronized (emitter) {
                delivery.send(emitter);
            }
        } catch (IOException | IllegalStateException e) {
            remove(memberId, emitter);
            log.debug("Mailbox stream dropped: member={} error={}", memberId, e.getClass().getSimpleName());
        }
    }

    private static SseEmitter.SseEventBuilder unread(int inbox) {
        return SseEmitter.event().name(UNREAD).data(Map.of("inbox", inbox), MediaType.APPLICATION_JSON);
    }

    int subscriberCount(long memberId) {
        return emitters.getOrDefault(memberId, Set.of()).size();
    }

    @FunctionalInterface
    private interface Delivery {
        void send(SseEmitter emitter) throws IOException;
    }
}
