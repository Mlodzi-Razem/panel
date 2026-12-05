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

package org.mlodzirazem.panel.services.panelapi.api.v1.community;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.announcements.AnnouncementService;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.Caller;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.CallerResolver;
import org.mlodzirazem.panel.services.panelapi.community.BindingView;
import org.mlodzirazem.panel.services.panelapi.community.ChatBindingService;
import org.mlodzirazem.panel.services.panelapi.community.CommunityActor;
import org.mlodzirazem.panel.services.panelapi.community.NewBinding;
import org.mlodzirazem.panel.services.panelapi.community.CommunityFeed;
import org.mlodzirazem.panel.services.panelapi.community.CommunityService;
import org.mlodzirazem.panel.services.panelapi.community.CommunityTab;
import org.mlodzirazem.panel.services.panelapi.community.CommunityThread;
import org.mlodzirazem.panel.services.panelapi.community.PostKind;
import org.mlodzirazem.panel.services.panelapi.core.error.InvalidInputException;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/community")
@RequiredArgsConstructor
@Transactional
public class CommunityController {
    private final CallerResolver callers;
    private final CommunityService community;
    private final AnnouncementService announcements;
    private final ChatBindingService bindings;

    public record CreateThreadRequest(@Nullable String kind, @Nullable String topic, @Nullable String text,
                                      @Nullable List<String> options) {
    }

    public record ReplyRequest(@Nullable String threadId, @Nullable String text) {
    }

    public record ReconnectRequest(@Nullable String spaceName) {
    }

    public record ImportResponse(int messages) {
    }

    public record BestAnswerRequest(@Nullable String threadId, @Nullable String replyId) {
    }

    @GetMapping("/threads")
    public CommunityFeed threads(@RequestParam(name = "tab", defaultValue = "ALL") String tab) {
        return community.feed(parseTab(tab), actor(callers.require()));
    }

    @PostMapping("/threads")
    @ResponseStatus(HttpStatus.CREATED)
    public CommunityThread create(@RequestBody CreateThreadRequest request) {
        PostKind kind = null;

        if (request.kind() != null) {
            try {
                kind = PostKind.valueOf(request.kind().strip().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                kind = null;
            }
        }

        return community.createThread(actor(callers.require()), kind, request.topic(), request.text(),
            request.options() == null ? List.of() : request.options());
    }

    @PostMapping("/replies")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reply(@RequestBody ReplyRequest request) {
        if (request.threadId() == null) {
            throw new InvalidInputException("INVALID_VALUE", "threadId is required");
        }

        community.reply(actor(callers.require()), request.threadId(), request.text());
    }

    @PostMapping("/reactions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void react(@RequestBody ReactionRequest request) {
        community.react(actor(callers.require()), request.messageId(), request.emoji());
    }

    public record ReactionRequest(@Nullable String messageId, @Nullable String emoji) {
    }

    @GetMapping("/bindings")
    public List<BindingView> bindings() {
        callers.requireBodiesManager();

        return bindings.list();
    }

    @PostMapping("/bindings")
    @ResponseStatus(HttpStatus.CREATED)
    public BindingView connect(@RequestBody NewBinding request) {
        return bindings.connect(actor(callers.requireBodiesManager()), request);
    }

    @PostMapping("/bindings/{id}/reconnect")
    public BindingView reconnect(@PathVariable("id") long id, @RequestBody ReconnectRequest request) {
        return bindings.reconnect(actor(callers.requireBodiesManager()), id, request.spaceName());
    }

    @PutMapping("/bindings/{id}")
    public BindingView update(@PathVariable("id") long id, @RequestBody BindingUpdateRequest request) {
        return bindings.update(actor(callers.requireBodiesManager()), id, request.membershipGroup(), request.driveFolderUrl());
    }

    public record BindingUpdateRequest(@Nullable String membershipGroup, @Nullable String driveFolderUrl) {
    }

    @PostMapping("/bindings/{id}/archive")
    public BindingView archive(@PathVariable("id") long id) {
        return bindings.archive(actor(callers.requireBodiesManager()), id);
    }

    @PostMapping("/bindings/{id}/switch-native")
    public BindingView switchNative(@PathVariable("id") long id) {
        return bindings.switchToNative(actor(callers.requireBodiesManager()), id);
    }

    @PostMapping("/bindings/{id}/import-history")
    public ImportResponse importHistory(@PathVariable("id") long id) {
        return new ImportResponse(bindings.importHistory(actor(callers.requireBodiesManager()), id));
    }

    @GetMapping("/channels")
    public List<BindingView> channels() {
        callers.requireBodiesManager();

        return bindings.nationalChannels();
    }

    @PostMapping("/channels")
    @ResponseStatus(HttpStatus.CREATED)
    public BindingView connectChannel(@RequestBody ReconnectRequest request) {
        return bindings.connectNationalChannel(callers.requireBodiesManager().id(), request.spaceName());
    }

    @DeleteMapping("/channels/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archiveChannel(@PathVariable("id") long id) {
        bindings.archiveNationalChannel(callers.requireBodiesManager().id(), id);
    }

    @PostMapping("/best-answer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void mark(@RequestBody BestAnswerRequest request) {
        if (request.threadId() == null || request.replyId() == null) {
            throw new InvalidInputException("INVALID_VALUE", "threadId and replyId are required");
        }

        community.markBestAnswer(actor(callers.require()), request.threadId(), request.replyId());
    }

    @DeleteMapping("/best-answer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(@RequestParam("threadId") String threadId) {
        community.clearBestAnswer(actor(callers.require()), threadId);
    }

    private CommunityActor actor(Caller caller) {
        TMember member = caller.member();
        String preferred = member.getPreferredName();
        String last = member.getPreferredNameLast();
        String label = preferred != null && !preferred.isBlank()
            ? preferred.strip()
            : (member.getPreferredNameFirst() + (last == null || last.isBlank() ? "" : " " + last.strip())).strip();
        boolean moderator = caller.canManageBodies()
            || announcements.publishableBodies(caller.id(), false).stream().anyMatch(b -> b.kind() == BodyKind.NATIONAL_BOARD);

        return new CommunityActor(caller.id(), label, moderator, caller.canManageBodies());
    }

    private static CommunityTab parseTab(String tab) {
        try {
            return CommunityTab.valueOf(tab.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new InvalidInputException("INVALID_VALUE", "Unknown tab");
        }
    }
}
