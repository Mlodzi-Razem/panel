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

package org.mlodzirazem.panel.services.panelapi.chatclient;

import org.jspecify.annotations.Nullable;

import java.util.List;

public final class ChatClientModels {
    private ChatClientModels() {
    }

    public enum SpaceType {
        SPACE,
        GROUP_CHAT,
        DIRECT_MESSAGE
    }

    public record SpaceSummary(
        String name,
        String displayName,
        SpaceType type,
        @Nullable String lastActiveTime,
        boolean unread
    ) {
    }

    public record SpacePage(List<SpaceSummary> spaces, @Nullable String nextPageToken) {
    }

    public record Sender(String name, String displayName, String type) {
    }

    public record AttachmentView(String name, String contentName, String contentType) {
    }

    public record ReactionSummary(String emoji, int count, boolean mine) {
    }

    public record ReactionUser(String name, String displayName, boolean mine) {
    }

    public record ReactionDetail(String emoji, int count, boolean mine, List<ReactionUser> users) {
    }

    public record QuotedMessage(String name, String sender, String text) {
    }

    public record MessageView(
        String name,
        Sender sender,
        String text,
        String formattedText,
        @Nullable String createTime,
        @Nullable String lastUpdateTime,
        String thread,
        boolean threadReply,
        boolean mine,
        @Nullable QuotedMessage quotedMessage,
        List<AttachmentView> attachments,
        List<ReactionSummary> reactions
    ) {
    }

    public record MessagePage(List<MessageView> messages, @Nullable String nextPageToken) {
    }

    public record PostRequest(@Nullable String text, @Nullable String thread, @Nullable String quote) {
        public PostRequest(@Nullable String text, @Nullable String thread) {
            this(text, thread, null);
        }
    }

    public record UploadFile(String filename, String mimeType, byte[] data) {
    }

    public record EditRequest(String text) {
    }

    public record ReactionRequest(String emoji) {
    }

    public record DirectRequest(String email) {
    }

    public record DirectResult(String space) {
    }

    public record AttachmentContent(String filename, String mimeType, byte[] data) {
    }
}
