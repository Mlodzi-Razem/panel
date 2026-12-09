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

package org.mlodzirazem.panel.services.panelapi.api.v1.mailbox;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.CallerResolver;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxException;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.AttachmentContent;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Contact;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.DraftResult;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ImageContent;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ImageMode;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Label;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ModifyRequest;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.OutgoingAttachment;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.SendRequest;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.SendResult;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Sender;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.SharedMailbox;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ThreadDetail;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ThreadPage;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Unread;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/mailbox")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "panel.mailbox.enabled", havingValue = "true")
public class MailboxController {
    private final CallerResolver callers;
    private final MailboxService mailbox;

    @GetMapping("/labels")
    public List<Label> labels() {
        return mailbox.labels(callers.require().id());
    }

    @GetMapping("/threads")
    public ThreadPage threads(
        @RequestParam(name = "label", required = false, defaultValue = "INBOX") String label,
        @RequestParam(name = "q", required = false) @Nullable String query,
        @RequestParam(name = "pageToken", required = false) @Nullable String pageToken,
        @RequestParam(name = "size", required = false, defaultValue = "50") int size
    ) {
        return mailbox.threads(callers.require().id(), label, query, pageToken, size);
    }

    @GetMapping("/threads/{id}")
    public ThreadDetail thread(
        @PathVariable("id") String id,
        @RequestParam(name = "images", required = false) @Nullable String images
    ) {
        ImageMode mode = "show".equalsIgnoreCase(images) ? ImageMode.SHOW : ImageMode.HIDE;

        return mailbox.thread(callers.require().id(), id, mode);
    }

    @PostMapping("/threads/{id}/modify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void modify(@PathVariable("id") String id, @RequestBody ModifyRequest request) {
        mailbox.modify(callers.require().id(), id, request);
    }

    @PostMapping("/threads/{id}/trash")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void trash(@PathVariable("id") String id) {
        mailbox.trash(callers.require().id(), id);
    }

    @PostMapping("/threads/{id}/untrash")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void untrash(@PathVariable("id") String id) {
        mailbox.untrash(callers.require().id(), id);
    }

    @GetMapping("/messages/{mid}/attachments/{aid}")
    public ResponseEntity<byte[]> attachment(@PathVariable("mid") String mid, @PathVariable("aid") String aid) {
        AttachmentContent content = mailbox.attachment(callers.require().id(), mid, aid);

        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_TYPE, safeType(content.mimeType()))
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename(content.filename(), StandardCharsets.UTF_8).build().toString())
            .header("X-Content-Type-Options", "nosniff")
            .header("Content-Security-Policy", "default-src 'none'; sandbox")
            .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
            .body(content.data());
    }

    @GetMapping("/image")
    public ResponseEntity<byte[]> image(
        @RequestParam(name = "u", required = false) @Nullable String url,
        @RequestParam(name = "s", required = false) @Nullable String signature
    ) {
        callers.require();
        ImageContent content = mailbox.image(url, signature);

        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_TYPE, safeType(content.contentType()))
            .header("X-Content-Type-Options", "nosniff")
            .header("Content-Security-Policy", "default-src 'none'; sandbox")
            .header(HttpHeaders.CACHE_CONTROL, "private, max-age=3600")
            .body(content.data());
    }

    @PostMapping(value = "/send", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SendResult sendMultipart(
        @RequestPart("message") SendRequest message,
        @RequestPart(name = "attachments", required = false) @Nullable List<MultipartFile> attachments
    ) {
        return mailbox.send(callers.require().id(), message, files(attachments));
    }

    @PostMapping(value = "/send", consumes = MediaType.APPLICATION_JSON_VALUE)
    public SendResult send(@RequestBody SendRequest message) {
        return mailbox.send(callers.require().id(), message, List.of());
    }

    @PostMapping(value = "/drafts", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DraftResult createDraftMultipart(
        @RequestPart("message") SendRequest message,
        @RequestPart(name = "attachments", required = false) @Nullable List<MultipartFile> attachments
    ) {
        return mailbox.createDraft(callers.require().id(), message, files(attachments));
    }

    @PostMapping(value = "/drafts", consumes = MediaType.APPLICATION_JSON_VALUE)
    public DraftResult createDraft(@RequestBody SendRequest message) {
        return mailbox.createDraft(callers.require().id(), message, List.of());
    }

    @PutMapping(value = "/drafts/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public DraftResult updateDraftMultipart(
        @PathVariable("id") String id,
        @RequestPart("message") SendRequest message,
        @RequestPart(name = "attachments", required = false) @Nullable List<MultipartFile> attachments
    ) {
        return mailbox.updateDraft(callers.require().id(), id, message, files(attachments));
    }

    @PutMapping(value = "/drafts/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public DraftResult updateDraft(@PathVariable("id") String id, @RequestBody SendRequest message) {
        return mailbox.updateDraft(callers.require().id(), id, message, List.of());
    }

    @GetMapping("/drafts/by-message/{messageId}")
    public DraftResult draftOfMessage(@PathVariable("messageId") String messageId) {
        return mailbox.draftOfMessage(callers.require().id(), messageId);
    }

    @DeleteMapping("/drafts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDraft(@PathVariable("id") String id) {
        mailbox.deleteDraft(callers.require().id(), id);
    }

    @GetMapping("/unread")
    public Unread unread() {
        return mailbox.unread(callers.require().id());
    }

    @GetMapping("/shared")
    public List<SharedMailbox> shared() {
        return mailbox.sharedMailboxes(callers.require().id());
    }

    @GetMapping("/senders")
    public List<Sender> senders() {
        return mailbox.senders(callers.require().id());
    }

    @GetMapping("/contacts")
    public List<Contact> contacts(@RequestParam(name = "q", required = false) @Nullable String query) {
        return mailbox.contacts(callers.require().id(), query);
    }

    private static List<OutgoingAttachment> files(@Nullable List<MultipartFile> uploads) {
        List<OutgoingAttachment> out = new ArrayList<>();

        if (uploads == null) {
            return out;
        }

        for (MultipartFile upload : uploads) {
            try {
                String name = upload.getOriginalFilename() == null ? "attachment" : upload.getOriginalFilename();
                String type = upload.getContentType() == null ? "application/octet-stream" : upload.getContentType();
                out.add(new OutgoingAttachment(name, type, upload.getBytes()));
            } catch (IOException e) {
                throw MailboxException.invalid("ATTACHMENT_UNREADABLE", "The attachment cannot be read");
            }
        }

        return out;
    }

    private static String safeType(String type) {
        try {
            return MediaType.parseMediaType(type).toString();
        } catch (RuntimeException e) {
            return MediaType.APPLICATION_OCTET_STREAM_VALUE;
        }
    }
}
