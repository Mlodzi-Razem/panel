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

import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;

public record ChatMessage(
    String name,
    String threadName,
    boolean threadReply,
    String text,
    @Nullable String senderName,
    Instant createdAt,
    int reactionCount,
    List<ChatAttachment> attachments,
    List<ChatReaction> reactions
) {
    public ChatMessage {
        attachments = List.copyOf(attachments);
        reactions = List.copyOf(reactions);
    }

    public ChatMessage(String name, String threadName, boolean threadReply, String text, @Nullable String senderName,
                       Instant createdAt, int reactionCount) {
        this(name, threadName, threadReply, text, senderName, createdAt, reactionCount, List.of(), List.of());
    }
}
