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

package org.mlodzirazem.panel.services.panelapi.api.v1.bodies;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.Caller;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.CallerResolver;
import org.mlodzirazem.panel.services.panelapi.bodies.BodyService;
import org.mlodzirazem.panel.services.panelapi.bodysync.AccessPreview;
import org.mlodzirazem.panel.services.panelapi.bodysync.AccessPreviewService;
import org.mlodzirazem.panel.services.panelapi.bodysync.BodyLinkedResources;
import org.mlodzirazem.panel.services.panelapi.bodysync.BodySyncService;
import org.mlodzirazem.panel.services.panelapi.bodysync.LinkedResource;
import org.mlodzirazem.panel.services.panelapi.bodysync.SyncReport;
import org.mlodzirazem.panel.services.panelapi.bodysync.SyncStatus;
import org.mlodzirazem.panel.services.panelapi.community.BindingView;
import org.mlodzirazem.panel.services.panelapi.community.ChatBindingService;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/bodies/{id}")
@RequiredArgsConstructor
@Transactional
public class BodyCompositionController {
    private final CallerResolver callers;
    private final BodyService bodies;
    private final AccessPreviewService previews;
    private final BodyLinkedResources resources;
    private final BodySyncService sync;
    private final ChatBindingService chatBindings;

    public record ChatChannelRequest(@Nullable String spaceName) {
    }

    public record LinkedResourceRequest(@Nullable String kind, @Nullable String address, @Nullable String label) {
    }

    public record ResourcesResponse(
        @Nullable String mainGroup,
        List<LinkedResource> linkedResources,
        List<AccessPreview.ChatSpace> chatSpaces
    ) {
    }

    public record SyncResponse(String mode, SyncStatus status) {
    }

    @GetMapping("/access-preview")
    public AccessPreview preview(@PathVariable("id") long id, @RequestParam("memberTypeId") long memberTypeId) {
        callers.requireCompositionManager(bodies.get(id));

        return previews.preview(id, memberTypeId);
    }

    @GetMapping("/resources")
    public ResourcesResponse resources(@PathVariable("id") long id) {
        TBody body = bodies.get(id);
        requireViewer(callers.require(), body);

        String main = body.getEmail() == null || body.getEmail().isBlank() ? null : body.getEmail().strip().toLowerCase();

        return new ResourcesResponse(main, resources.list(id), previews.chatSpaces(id));
    }

    @PostMapping("/linked-resources")
    @ResponseStatus(HttpStatus.CREATED)
    public LinkedResource addResource(@PathVariable("id") long id, @RequestBody LinkedResourceRequest request) {
        Caller caller = callers.require();
        bodies.get(id);
        requireResourceAdmin(caller);

        LinkedResource created = resources.add(caller.id(), id, request.kind(), request.address(), request.label());
        sync.markPending(id);
        sync.sync(id);

        return created;
    }

    @DeleteMapping("/linked-resources/{resourceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeResource(@PathVariable("id") long id, @PathVariable("resourceId") long resourceId) {
        requireResourceAdmin(callers.require());
        bodies.get(id);

        resources.remove(id, resourceId);
        sync.markPending(id);
        sync.sync(id);
    }

    @PostMapping("/chat-channels")
    @ResponseStatus(HttpStatus.CREATED)
    public BindingView addChatChannel(@PathVariable("id") long id, @RequestBody ChatChannelRequest request) {
        Caller caller = callers.require();
        bodies.get(id);
        requireResourceAdmin(caller);

        return chatBindings.connectChannel(caller.id(), id, request.spaceName());
    }

    @DeleteMapping("/chat-channels/{bindingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeChatChannel(@PathVariable("id") long id, @PathVariable("bindingId") long bindingId) {
        Caller caller = callers.require();
        bodies.get(id);
        requireResourceAdmin(caller);

        chatBindings.archiveChannel(caller.id(), id, bindingId);
    }

    @GetMapping("/sync")
    public SyncResponse status(@PathVariable("id") long id) {
        callers.requireCompositionManager(bodies.get(id));

        return new SyncResponse(sync.mode().name(), sync.status(id));
    }

    @PostMapping("/sync/report")
    public SyncReport report(@PathVariable("id") long id) {
        callers.requireCompositionManager(bodies.get(id));

        return sync.report(id);
    }

    @PostMapping("/sync/run")
    public SyncResponse run(@PathVariable("id") long id) {
        callers.requireCompositionManager(bodies.get(id));

        SyncStatus status = sync.sync(id);

        return new SyncResponse(sync.mode().name(), status);
    }

    private static void requireViewer(Caller caller, TBody body) {
        if (!caller.canManageComposition(body) && !caller.canManageLinkedResources()) {
            throw new ForbiddenException("BODY_COMPOSITION_MANAGE or ORGANS_ADMIN is required for this organ");
        }
    }

    private static void requireResourceAdmin(Caller caller) {
        if (!caller.canManageLinkedResources()) {
            throw new ForbiddenException("ORGANS_ADMIN is required");
        }
    }
}
