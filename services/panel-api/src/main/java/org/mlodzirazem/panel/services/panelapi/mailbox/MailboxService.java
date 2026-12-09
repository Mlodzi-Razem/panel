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

import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.AttachmentContent;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Contact;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.DraftResult;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ImageContent;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ImageMode;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Label;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ModifyRequest;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.OutgoingAttachment;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.SendRequest;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Sender;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.SharedMailbox;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.SendResult;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ThreadDetail;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ThreadPage;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Unread;
import org.jspecify.annotations.Nullable;

import java.util.List;

public interface MailboxService {
    List<Label> labels(long memberId);

    ThreadPage threads(long memberId, @Nullable String label, @Nullable String query, @Nullable String pageToken, int size);

    ThreadDetail thread(long memberId, String threadId, ImageMode images);

    void modify(long memberId, String threadId, ModifyRequest request);

    void trash(long memberId, String threadId);

    void untrash(long memberId, String threadId);

    AttachmentContent attachment(long memberId, String messageId, String attachmentId);

    ImageContent image(String url, String signature);

    SendResult send(long memberId, SendRequest request, List<OutgoingAttachment> attachments);

    DraftResult createDraft(long memberId, SendRequest request, List<OutgoingAttachment> attachments);

    DraftResult updateDraft(long memberId, String draftId, SendRequest request, List<OutgoingAttachment> attachments);

    void deleteDraft(long memberId, String draftId);

    DraftResult draftOfMessage(long memberId, String messageId);

    Unread unread(long memberId);

    List<Contact> contacts(long memberId, @Nullable String query);

    List<SharedMailbox> sharedMailboxes(long memberId);

    List<Sender> senders(long memberId);

    default void invalidate(long memberId) {
    }
}
