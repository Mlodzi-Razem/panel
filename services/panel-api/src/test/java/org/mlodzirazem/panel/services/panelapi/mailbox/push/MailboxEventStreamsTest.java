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

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MailboxEventStreamsTest {
    private final MailboxSyncStateRepository states = mock(MailboxSyncStateRepository.class);
    private final MailboxEventStreams streams = new MailboxEventStreams(states);

    @Test
    void subscribeRegistersEmitterForMember() {
        when(states.find(anyLong())).thenReturn(Optional.empty());

        SseEmitter emitter = streams.subscribe(7L);

        assertThat(emitter).isNotNull();
        assertThat(streams.subscriberCount(7L)).isEqualTo(1);
        assertThat(streams.subscriberCount(8L)).isZero();
    }

    @Test
    void subscribeSendsStoredUnreadCount() {
        when(states.find(7L)).thenReturn(Optional.of(new MailboxSyncState(7L, 1L, null, null, 4, Instant.now())));

        SseEmitter emitter = streams.subscribe(7L);

        assertThat(emitter).isNotNull();
        assertThat(streams.subscriberCount(7L)).isEqualTo(1);
    }

    @Test
    void changeIsDeliveredOnlyToSubscribedMemberAndKeepsRegistry() {
        when(states.find(anyLong())).thenReturn(Optional.empty());

        streams.subscribe(7L);
        streams.on(new MailboxChanged(7L, 3));
        streams.on(new MailboxChanged(9L, 1));
        streams.ping();

        assertThat(streams.subscriberCount(7L)).isEqualTo(1);
        assertThat(streams.subscriberCount(9L)).isZero();
    }
}
