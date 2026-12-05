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
import java.util.Comparator;
import java.util.List;

public record ChatThread(
    String id,
    String startMessageId,
    String text,
    @Nullable String senderName,
    Instant createdAt,
    int startReactions,
    List<ChatReply> replies,
    List<ChatAttachment> attachments,
    List<ChatReaction> reactions
) {
    public ChatThread {
        replies = List.copyOf(replies);
        attachments = List.copyOf(attachments);
        reactions = List.copyOf(reactions);
    }

    public ChatThread(String id, String startMessageId, String text, @Nullable String senderName, Instant createdAt,
                      int startReactions, List<ChatReply> replies) {
        this(id, startMessageId, text, senderName, createdAt, startReactions, replies, List.of(), List.of());
    }

    public int replyCount() {
        return replies.size();
    }

    public int reactionCount() {
        return startReactions + replies.stream().mapToInt(ChatReply::reactionCount).sum();
    }

    public Instant lastActivityAt() {
        return replies.stream().map(ChatReply::createdAt).max(Comparator.naturalOrder())
            .filter(t -> t.isAfter(createdAt)).orElse(createdAt);
    }
}
