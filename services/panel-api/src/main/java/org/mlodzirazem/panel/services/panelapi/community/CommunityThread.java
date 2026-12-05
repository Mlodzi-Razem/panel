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

public record CommunityThread(
    String id,
    String messageId,
    PostKind kind,
    @Nullable String topic,
    String text,
    List<String> options,
    String authorLabel,
    Instant createdAt,
    Instant lastActivityAt,
    int replyCount,
    int reactionCount,
    @Nullable BestAnswer bestAnswer,
    boolean canMarkBestAnswer,
    List<Reply> replies,
    String url,
    List<ChatAttachment> attachments,
    List<ChatReaction> reactions
) {
    public CommunityThread {
        options = List.copyOf(options);
        replies = List.copyOf(replies);
        attachments = List.copyOf(attachments);
        reactions = List.copyOf(reactions);
    }

    public record Reply(String id, String text, String authorLabel, Instant createdAt, int reactionCount,
                        List<ChatAttachment> attachments, List<ChatReaction> reactions) {
        public Reply {
            attachments = List.copyOf(attachments);
            reactions = List.copyOf(reactions);
        }
    }

    public record BestAnswer(String replyId, String text, String authorLabel) {
    }

    public record TopicCount(String topic, int threads) {
    }

    public record Sidebar(List<TopicCount> topics, List<CommunityThread> unanswered) {
    }
}
