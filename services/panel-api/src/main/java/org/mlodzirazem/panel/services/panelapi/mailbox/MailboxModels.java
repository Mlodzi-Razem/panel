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

package org.mlodzirazem.panel.services.panelapi.mailbox;

import org.jspecify.annotations.Nullable;

import java.util.List;

public final class MailboxModels {
    private MailboxModels() {
    }

    public enum LabelType {
        SYSTEM,
        USER
    }

    public enum ImageMode {
        HIDE,
        SHOW
    }

    public record Label(String id, String name, LabelType type, int unread, int total) {
    }

    public record Address(String name, String email) {
    }

    public record ThreadSummary(
        String id,
        String subject,
        String snippet,
        Address from,
        int participants,
        @Nullable String date,
        boolean unread,
        boolean starred,
        boolean hasAttachments,
        List<String> labelIds,
        int messageCount
    ) {
    }

    public record ThreadPage(List<ThreadSummary> threads, @Nullable String nextPageToken) {
    }

    public record AttachmentView(
        String id,
        String filename,
        String mimeType,
        long size,
        boolean inline,
        @Nullable String contentId
    ) {
    }

    public record MessageHeaders(@Nullable String messageId, @Nullable String references, @Nullable String inReplyTo) {
    }

    public record MessageView(
        String id,
        Address from,
        List<Address> to,
        List<Address> cc,
        @Nullable String date,
        boolean unread,
        boolean starred,
        @Nullable String html,
        String text,
        boolean hasRemoteImages,
        List<AttachmentView> attachments,
        MessageHeaders headers
    ) {
    }

    public record ThreadDetail(String id, String subject, List<String> labelIds, List<MessageView> messages) {
    }

    public record ModifyRequest(@Nullable List<String> addLabelIds, @Nullable List<String> removeLabelIds) {
    }

    public record SendRequest(
        @Nullable List<String> to,
        @Nullable List<String> cc,
        @Nullable List<String> bcc,
        @Nullable String subject,
        @Nullable String html,
        @Nullable String text,
        @Nullable String threadId,
        @Nullable String inReplyTo,
        @Nullable String references,
        @Nullable String draftId,
        @Nullable List<AttachmentRef> keep,
        @Nullable String from
    ) {
        public SendRequest(@Nullable List<String> to, @Nullable List<String> cc, @Nullable List<String> bcc,
                           @Nullable String subject, @Nullable String html, @Nullable String text,
                           @Nullable String threadId, @Nullable String inReplyTo, @Nullable String references,
                           @Nullable String draftId, @Nullable List<AttachmentRef> keep) {
            this(to, cc, bcc, subject, html, text, threadId, inReplyTo, references, draftId, keep, null);
        }

        public SendRequest(@Nullable List<String> to, @Nullable List<String> cc, @Nullable List<String> bcc,
                           @Nullable String subject, @Nullable String html, @Nullable String text,
                           @Nullable String threadId, @Nullable String inReplyTo, @Nullable String references,
                           @Nullable String draftId) {
            this(to, cc, bcc, subject, html, text, threadId, inReplyTo, references, draftId, null, null);
        }
    }

    public record AttachmentRef(String messageId, String attachmentId) {
    }

    public record OutgoingAttachment(String filename, String contentType, byte[] data) {
    }

    public record SendResult(String id, String threadId) {
    }

    public record DraftResult(String id, String messageId, String threadId, List<AttachmentView> attachments,
                              List<String> bcc) {
    }

    public record Unread(int inbox) {
    }

    public record SharedMailbox(long bodyId, String name, String address) {
    }

    public record Sender(String email, String name, boolean primary) {
    }

    public record Contact(String name, String email) {
    }

    public record AttachmentContent(String filename, String mimeType, byte[] data) {
    }

    public record ImageContent(String contentType, byte[] data) {
    }
}
