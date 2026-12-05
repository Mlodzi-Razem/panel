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

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.core.error.InvalidInputException;
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleAccess;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleScopes;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleUserTokens;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.community.TChatBinding;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.community.TChatBindingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Transactional(noRollbackFor = ConflictException.class)
public class ChatBindingService {
    public static final String GOOGLE_CHAT = "GOOGLE_CHAT";
    public static final String PANEL_NATIVE = "PANEL_NATIVE";
    public static final String ACTIVE = "ACTIVE";
    public static final String MISSING = "MISSING";
    public static final String ARCHIVED = "ARCHIVED";
    public static final String OWNER_COMMUNITY = "COMMUNITY";
    private static final Set<String> OWNER_KINDS = Set.of(OWNER_COMMUNITY, "BODY", "DISTRICT", "GROUP");
    private static final Set<String> PURPOSES = Set.of("GENERAL", "ANNOUNCEMENTS");
    public static final String CHANNEL = "CHANNEL";
    private static final Pattern SPACE = Pattern.compile("^spaces/[A-Za-z0-9_-]{1,100}$");
    private static final Pattern CODE = Pattern.compile("^[A-Z0-9_]{1,40}$");
    private static final Pattern ID = Pattern.compile("^[0-9]{1,18}$");
    private static final Pattern GROUP_ADDRESS = Pattern.compile("^[^@\\s]{1,100}@[A-Za-z0-9.-]{1,100}$");
    private static final int MAX_HISTORY_PAGES = 100;

    private final TChatBindingRepository bindings;
    private final ChatArchive archive;
    private final ChatSpaceClient chat;
    private final CommunityProperties properties;
    private final AuditLog auditLog;
    private final Clock clock;
    private final GoogleUserTokens userTokens;

    @Transactional(readOnly = true)
    public List<BindingView> list() {
        return bindings.findAllByOrderByIdAsc().stream().filter(b -> !b.getPurpose().equals(CHANNEL)).map(this::view).toList();
    }

    public BindingView connect(CommunityActor actor, NewBinding request) {
        requireAdmin(actor);
        String kind = oneOf(request.ownerKind(), OWNER_KINDS, "ownerKind");
        String ref = request.ownerRef() == null ? "" : request.ownerRef().strip();
        String purpose = request.purpose() == null ? "GENERAL" : oneOf(request.purpose(), PURPOSES, "purpose");
        String provider = oneOf(request.provider(), Set.of(GOOGLE_CHAT, PANEL_NATIVE), "provider");

        if (!(OWNER_KINDS.contains(kind) && (kind.equals("BODY") || kind.equals("DISTRICT") ? ID : CODE).matcher(ref).matches())) {
            throw new InvalidInputException("INVALID_VALUE", "ownerRef does not fit the owner kind");
        }
        if (bindings.findLive(kind, ref, purpose).isPresent()) {
            throw new ConflictException("BINDING_EXISTS", "This owner already has a binding for this purpose; reconnect or archive it");
        }

        TChatBinding binding = new TChatBinding();
        binding.setOwnerKind(kind);
        binding.setOwnerRef(ref);
        binding.setPurpose(purpose);
        binding.setProvider(provider);
        binding.setMembershipGroup(optionalGroup(request.membershipGroup()));
        binding.setDriveFolderUrl(optionalDrive(request.driveFolderUrl()));
        binding.setCreatedAt(now());
        binding.setCreatedById(actor.memberId());

        if (provider.equals(GOOGLE_CHAT)) {
            ChatSpaceInfo info = verify(request.spaceName());
            binding.setSpaceName(info.name());
            binding.setDisplayNameCached(info.displayName());
            binding.setLastSeenAt(now());
        } else {
            binding.setDisplayNameCached("Panel");
        }

        bindings.saveAndFlush(binding);
        auditLog.record("community :: binding-connect", AuditPayload.of("bindingId", binding.getId())
            .withFields(List.of("ownerKind", "ownerRef", "provider", provider.equals(GOOGLE_CHAT) ? "spaceName" : "provider")));

        return view(binding);
    }

    public BindingView connectChannel(long actorMemberId, long bodyId, @Nullable String spaceName) {
        return connectChannel(actorMemberId, "BODY", Long.toString(bodyId), spaceName);
    }

    public BindingView connectNationalChannel(long actorMemberId, @Nullable String spaceName) {
        return connectChannel(actorMemberId, OWNER_COMMUNITY, properties.community(), spaceName);
    }

    @Transactional(readOnly = true)
    public List<BindingView> nationalChannels() {
        return bindings.findAllByOrderByIdAsc().stream()
            .filter(b -> b.getPurpose().equals(CHANNEL) && b.getOwnerKind().equals(OWNER_COMMUNITY)
                && b.getOwnerRef().equals(properties.community()) && !b.getState().equals(ARCHIVED))
            .map(this::view)
            .toList();
    }

    public void archiveNationalChannel(long actorMemberId, long id) {
        archiveChannel(actorMemberId, OWNER_COMMUNITY, properties.community(), id);
    }

    private BindingView connectChannel(long actorMemberId, String ownerKind, String ownerRef, @Nullable String spaceName) {
        ChatSpaceInfo info = verifyAs(actorMemberId, spaceName);

        if (bindings.findLiveChannel(info.name()).isPresent()) {
            throw new ConflictException("CHANNEL_ALREADY_LINKED", "This space is already linked to an organ");
        }

        TChatBinding binding = new TChatBinding();
        binding.setOwnerKind(ownerKind);
        binding.setOwnerRef(ownerRef);
        binding.setPurpose(CHANNEL);
        binding.setProvider(GOOGLE_CHAT);
        binding.setSpaceName(info.name());
        binding.setDisplayNameCached(info.displayName());
        binding.setLastSeenAt(now());
        binding.setCreatedAt(now());
        binding.setCreatedById(actorMemberId);
        bindings.saveAndFlush(binding);
        auditLog.record("community :: channel-connect", AuditPayload.of("bindingId", binding.getId())
            .withFields(List.of("ownerRef", "spaceName")));

        return view(binding);
    }

    public void archiveChannel(long actorMemberId, long bodyId, long id) {
        archiveChannel(actorMemberId, "BODY", Long.toString(bodyId), id);
    }

    private void archiveChannel(long actorMemberId, String ownerKind, String ownerRef, long id) {
        TChatBinding binding = require(id);

        if (!binding.getPurpose().equals(CHANNEL) || !binding.getOwnerKind().equals(ownerKind)
            || !binding.getOwnerRef().equals(ownerRef)) {
            throw new NotFoundException("Binding", id);
        }

        binding.setState(ARCHIVED);
        binding.setUpdatedAt(now());
        binding.setUpdatedById(actorMemberId);
        bindings.saveAndFlush(binding);
        auditLog.record("community :: channel-archive", AuditPayload.of("bindingId", id));
    }

    public BindingView reconnect(CommunityActor actor, long id, @Nullable String spaceName) {
        requireAdmin(actor);
        TChatBinding binding = require(id);
        ChatSpaceInfo info = verify(spaceName);

        binding.setProvider(GOOGLE_CHAT);
        binding.setSpaceName(info.name());
        binding.setDisplayNameCached(info.displayName());
        binding.setState(ACTIVE);
        binding.setMissingSince(null);
        binding.setLastErrorCode(null);
        binding.setLastSeenAt(now());
        touch(binding, actor);
        auditLog.record("community :: binding-reconnect", AuditPayload.of("bindingId", id).withFields(List.of("spaceName")));

        return view(binding);
    }

    public BindingView archive(CommunityActor actor, long id) {
        requireAdmin(actor);
        TChatBinding binding = require(id);
        binding.setState(ARCHIVED);
        touch(binding, actor);
        auditLog.record("community :: binding-archive", AuditPayload.of("bindingId", id));

        return view(binding);
    }

    public BindingView update(CommunityActor actor, long id, @Nullable String membershipGroup, @Nullable String driveFolderUrl) {
        requireAdmin(actor);
        TChatBinding binding = require(id);

        if (binding.getState().equals(ARCHIVED)) {
            throw new ConflictException("BINDING_ARCHIVED", "An archived binding cannot be changed");
        }

        binding.setMembershipGroup(optionalGroup(membershipGroup));
        binding.setDriveFolderUrl(optionalDrive(driveFolderUrl));
        touch(binding, actor);
        auditLog.record("community :: binding-update", AuditPayload.of("bindingId", id)
            .withFields(List.of("membershipGroup", "driveFolderUrl")));

        return view(binding);
    }

    public BindingView switchToNative(CommunityActor actor, long id) {
        requireAdmin(actor);
        TChatBinding binding = require(id);
        binding.setProvider(PANEL_NATIVE);
        binding.setState(ACTIVE);
        binding.setMissingSince(null);
        binding.setLastErrorCode(null);
        touch(binding, actor);
        auditLog.record("community :: binding-switch-native", AuditPayload.of("bindingId", id).withFields(List.of("provider")));

        return view(binding);
    }

    public int importHistory(CommunityActor actor, long id) {
        requireAdmin(actor);

        if (!properties.historyImportEnabled()) {
            throw new ConflictException("IMPORT_DISABLED", "The history import is switched off");
        }

        TChatBinding binding = require(id);

        if (!binding.getProvider().equals(GOOGLE_CHAT) || !binding.getState().equals(ACTIVE) || binding.getSpaceName() == null) {
            throw new ConflictException("IMPORT_NOT_POSSIBLE", "Only an active Google Chat binding can import history");
        }

        int count = 0;
        String token = null;

        try {
            for (int page = 0; page < MAX_HISTORY_PAGES; page++) {
                ChatMessagesPage batch = chat.listAllMessages(binding.getSpaceName(), token);

                for (ChatMessage m : batch.messages()) {
                    if (!m.threadName().isEmpty()) {
                        archive.upsert(binding, m, null);
                        count++;
                    }
                }

                token = batch.nextPageToken();

                if (token == null) {
                    break;
                }
            }
        } catch (CommunityBackendException e) {
            if (e.isGone()) {
                markMissing(binding, e.code());
            }

            throw new ConflictException("COMMUNITY_UNAVAILABLE", "The space did not answer (" + e.code() + "); imported so far: " + count);
        }

        auditLog.record("community :: history-import", AuditPayload.of("bindingId", id));

        return count;
    }

    @Transactional(readOnly = true)
    public java.util.Optional<TChatBinding> kawiarnia() {
        return bindings.findLive(OWNER_COMMUNITY, properties.community(), "GENERAL");
    }

    public void markMissing(TChatBinding binding, String errorCode) {
        if (!binding.getState().equals(MISSING)) {
            binding.setState(MISSING);
            binding.setMissingSince(now());
            auditLog.record("community :: binding-missing", AuditPayload.of("bindingId", binding.getId()));
        }

        binding.setLastErrorCode(errorCode);
        bindings.save(binding);
    }

    public void markSeen(TChatBinding binding) {
        binding.setLastSeenAt(now());
        binding.setLastErrorCode(null);
        bindings.save(binding);
    }

    private ChatSpaceInfo verify(@Nullable String spaceName) {
        return verifyWith(spaceName, null);
    }

    private ChatSpaceInfo verifyAs(long memberId, @Nullable String spaceName) {
        String bearer = userTokens.access(memberId, Set.of(GoogleScopes.CHAT_SPACES_READONLY))
            .map(GoogleAccess::accessToken)
            .orElse(null);

        return verifyWith(spaceName, bearer);
    }

    private ChatSpaceInfo verifyWith(@Nullable String spaceName, @Nullable String bearer) {
        String name = spaceName == null ? "" : spaceName.strip();

        if (!SPACE.matcher(name).matches()) {
            throw new InvalidInputException("INVALID_VALUE", "The space is given by its resource name, spaces/...");
        }

        try {
            return bearer == null ? chat.space(name) : chat.spaceAs(bearer, name);
        } catch (CommunityBackendException e) {
            if (e.isGone()) {
                throw new InvalidInputException("SPACE_NOT_FOUND", "The space does not exist or the Panel has no access to it");
            }

            throw new ConflictException("COMMUNITY_UNAVAILABLE", "The space could not be checked (" + e.code() + ")");
        }
    }

    private TChatBinding require(long id) {
        return bindings.findById(id).orElseThrow(() -> new NotFoundException("Binding", id));
    }

    private void touch(TChatBinding binding, CommunityActor actor) {
        binding.setUpdatedAt(now());
        binding.setUpdatedById(actor.memberId());
        bindings.saveAndFlush(binding);
    }

    private BindingView view(TChatBinding b) {
        String spaceUrl = b.getSpaceName() == null ? null : chat.spaceUrl(b.getSpaceName());

        return new BindingView(b.getId(), b.getOwnerKind(), b.getOwnerRef(), b.getPurpose(), b.getProvider(), b.getSpaceName(),
            b.getDisplayNameCached(), b.getMembershipGroup(), b.getDriveFolderUrl(), b.getState(), b.getMissingSince(),
            b.getLastSeenAt(), b.getLastErrorCode(), spaceUrl == null || spaceUrl.isEmpty() ? null : spaceUrl);
    }

    private static void requireAdmin(CommunityActor actor) {
        if (!actor.admin()) {
            throw new ForbiddenException("BINDING_NOT_ALLOWED", "Bindings are managed by admins");
        }
    }

    private static String oneOf(@Nullable String value, Set<String> allowed, String field) {
        String v = value == null ? "" : value.strip().toUpperCase(java.util.Locale.ROOT);

        if (!allowed.contains(v)) {
            throw new InvalidInputException("INVALID_VALUE", "Unknown " + field);
        }

        return v;
    }

    private static @Nullable String optionalGroup(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (!GROUP_ADDRESS.matcher(value.strip()).matches()) {
            throw new InvalidInputException("INVALID_VALUE", "The membership group is a Google group address");
        }

        return value.strip().toLowerCase(java.util.Locale.ROOT);
    }

    private static @Nullable String optionalDrive(@Nullable String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (!value.strip().matches("(?i)^https://\\S{1,480}$")) {
            throw new InvalidInputException("INVALID_VALUE", "The shared drive link must be an https address");
        }

        return value.strip();
    }

    private ZonedDateTime now() {
        return ZonedDateTime.now(clock).withZoneSameInstant(ZoneOffset.UTC);
    }
}
