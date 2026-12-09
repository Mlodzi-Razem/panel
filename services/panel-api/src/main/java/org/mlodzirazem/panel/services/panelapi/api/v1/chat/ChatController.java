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

package org.mlodzirazem.panel.services.panelapi.api.v1.chat;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.CallerResolver;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientException;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.AttachmentContent;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.DirectRequest;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.DirectResult;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.EditRequest;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.MessagePage;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.MessageView;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.PostRequest;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.ReactionDetail;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.ReactionRequest;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.SpacePage;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.UploadFile;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientService;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Contact;
import org.mlodzirazem.panel.services.panelapi.mailbox.PeopleDirectory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
@RequestMapping("/chat")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "panel.chatclient.enabled", havingValue = "true")
public class ChatController {
    static final int PEOPLE_LIMIT = 10;

    private final CallerResolver callers;
    private final ChatClientService chat;
    private final ChatTeamsQuery teams;
    private final PeopleDirectory people;

    @GetMapping("/spaces")
    public SpacePage spaces(@RequestParam(name = "pageToken", required = false) @Nullable String pageToken) {
        return chat.spaces(callers.require().id(), pageToken);
    }

    @PostMapping("/teams")
    public ChatTeamsQuery.Teams teams(@RequestBody(required = false) @Nullable TeamsRequest request) {
        callers.require();

        return teams.list(request == null || request.spaces() == null ? List.of() : request.spaces());
    }

    public record TeamsRequest(@Nullable List<String> spaces) {
    }

    @GetMapping("/spaces/{space}/messages")
    public MessagePage messages(
        @PathVariable("space") String space,
        @RequestParam(name = "pageToken", required = false) @Nullable String pageToken,
        @RequestParam(name = "thread", required = false) @Nullable String thread
    ) {
        return chat.messages(callers.require().id(), space, pageToken, thread);
    }

    @PostMapping(value = "/spaces/{space}/messages", consumes = MediaType.APPLICATION_JSON_VALUE)
    public MessageView post(@PathVariable("space") String space, @RequestBody PostRequest request) {
        return chat.post(callers.require().id(), space, request);
    }

    @PostMapping(value = "/spaces/{space}/messages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MessageView postWithFiles(
        @PathVariable("space") String space,
        @RequestPart("message") PostRequest request,
        @RequestPart(name = "files", required = false) @Nullable List<MultipartFile> files
    ) {
        return chat.post(callers.require().id(), space, request, uploads(files));
    }

    @PatchMapping("/messages/{message}")
    public MessageView edit(@PathVariable("message") String message, @RequestBody EditRequest request) {
        return chat.edit(callers.require().id(), message, request.text());
    }

    @DeleteMapping("/messages/{message}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("message") String message) {
        chat.delete(callers.require().id(), message);
    }

    @GetMapping("/messages/{message}/reactions")
    public List<ReactionDetail> reactions(@PathVariable("message") String message) {
        return chat.reactions(callers.require().id(), message);
    }

    @PostMapping("/messages/{message}/reactions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addReaction(@PathVariable("message") String message, @RequestBody ReactionRequest request) {
        chat.addReaction(callers.require().id(), message, request.emoji());
    }

    @DeleteMapping("/messages/{message}/reactions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeReaction(@PathVariable("message") String message, @RequestParam("emoji") String emoji) {
        chat.removeReaction(callers.require().id(), message, emoji);
    }

    @PostMapping("/spaces/{space}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@PathVariable("space") String space) {
        chat.markRead(callers.require().id(), space);
    }

    @GetMapping("/people")
    public List<Contact> people(@RequestParam(name = "q", required = false) @Nullable String query) {
        callers.require();

        if (query == null || query.strip().length() < 2 || query.length() > 100) {
            return List.of();
        }

        return people.search(query, PEOPLE_LIMIT);
    }

    @PostMapping("/direct")
    public DirectResult direct(@RequestBody DirectRequest request) {
        return chat.direct(callers.require().id(), request.email());
    }

    @GetMapping("/attachments/{attachment}")
    public ResponseEntity<byte[]> attachment(@PathVariable("attachment") String attachment) {
        AttachmentContent content = chat.attachment(callers.require().id(), attachment);

        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_TYPE, safeType(content.mimeType()))
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename(content.filename(), StandardCharsets.UTF_8).build().toString())
            .header("X-Content-Type-Options", "nosniff")
            .header("Content-Security-Policy", "default-src 'none'; sandbox")
            .header(HttpHeaders.CACHE_CONTROL, "private, max-age=86400, immutable")
            .body(content.data());
    }

    private static List<UploadFile> uploads(@Nullable List<MultipartFile> files) {
        List<UploadFile> out = new ArrayList<>();

        if (files == null) {
            return out;
        }

        for (MultipartFile file : files) {
            try {
                out.add(new UploadFile(
                    file.getOriginalFilename() == null ? "attachment" : file.getOriginalFilename(),
                    file.getContentType() == null ? MediaType.APPLICATION_OCTET_STREAM_VALUE : file.getContentType(),
                    file.getBytes()));
            } catch (IOException e) {
                throw ChatClientException.invalid("CHAT_ATTACHMENT_UNREADABLE", "The attachment cannot be read");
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
