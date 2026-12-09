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

package org.mlodzirazem.panel.services.panelapi.chatclient.impl;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientException;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.AttachmentContent;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.DirectResult;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.MessagePage;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.MessageView;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.PostRequest;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.ReactionDetail;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.ReactionSummary;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.ReactionUser;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.SpacePage;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.SpaceSummary;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.SpaceType;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.UploadFile;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientService;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleAccess;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleScopes;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleUserTokens;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
class DefaultChatClientService implements ChatClientService {
    static final int CHAT_CONCURRENCY = 6;
    static final int PAGE_SIZE = 50;
    static final int MAX_TEXT_BYTES = 32000;
    static final int MAX_UPLOAD_FILES = 10;
    static final long MAX_UPLOAD_BYTES = 25L * 1024 * 1024;
    private static final String SPACE_PATTERN = "spaces/[A-Za-z0-9_-]{1,128}";
    private static final Pattern SPACE = Pattern.compile(SPACE_PATTERN);
    private static final Pattern MESSAGE = Pattern.compile(SPACE_PATTERN + "/messages/[A-Za-z0-9_.-]{1,256}");
    private static final Pattern THREAD = Pattern.compile(SPACE_PATTERN + "/threads/[A-Za-z0-9_.-]{1,256}");
    private static final Pattern ATTACHMENT = Pattern.compile(
        SPACE_PATTERN + "/messages/[A-Za-z0-9_.-]{1,256}/attachments/[A-Za-z0-9_.=+-]{1,512}");
    private static final Pattern MEDIA = Pattern.compile("[A-Za-z0-9_.=+/-]{1,2048}");
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+'-]{1,64}@[A-Za-z0-9.-]{1,255}");
    private static final Pattern PAGE_TOKEN = Pattern.compile("[A-Za-z0-9_=+/.-]{1,1024}");

    private static final Set<String> SPACES_SCOPES = Set.of(GoogleScopes.CHAT_SPACES_READONLY,
        GoogleScopes.CHAT_READSTATE, GoogleScopes.CHAT_MEMBERSHIPS);
    private static final Set<String> MESSAGES_SCOPES = Set.of(GoogleScopes.CHAT_MESSAGES);
    private static final Set<String> READ_SCOPES = Set.of(GoogleScopes.CHAT_READSTATE);
    private static final Set<String> FIND_SCOPES = Set.of(GoogleScopes.CHAT_SPACES_READONLY);
    private static final Set<String> SETUP_SCOPES = Set.of(GoogleScopes.CHAT_SPACES_READONLY,
        GoogleScopes.CHAT_SPACES_CREATE);

    private record Key(long memberId, String value) {
    }

    private final GoogleUserTokens tokens;
    private final ChatApiClient client;
    private final AuditLog auditLog;
    private final Cache<Key, String> names;
    private final Cache<Key, Boolean> denied;
    private final Cache<Long, String> selves;
    private final Cache<Key, Set<String>> ownReactions;
    private final Cache<Key, UnreadMark> unreadMarks;

    private record UnreadMark(String lastActive, boolean unread) {
    }

    DefaultChatClientService(GoogleUserTokens tokens, ChatApiClient client, AuditLog auditLog, int cacheSeconds) {
        this.tokens = tokens;
        this.client = client;
        this.auditLog = auditLog;
        this.names = Caffeine.newBuilder().maximumSize(5000).expireAfterWrite(Duration.ofSeconds(Math.max(cacheSeconds, 600))).build();
        this.denied = Caffeine.newBuilder().maximumSize(5000).expireAfterWrite(Duration.ofMinutes(10)).build();
        this.unreadMarks = Caffeine.newBuilder().maximumSize(20000).expireAfterWrite(Duration.ofSeconds(60)).build();
        this.ownReactions = Caffeine.newBuilder().maximumSize(20000).expireAfterWrite(Duration.ofSeconds(60)).build();
        this.selves = Caffeine.newBuilder().maximumSize(5000).expireAfterWrite(Duration.ofMinutes(30)).build();
    }

    @Override
    public SpacePage spaces(long memberId, @Nullable String pageToken) {
        checkToken(pageToken);
        GoogleAccess access = access(memberId, SPACES_SCOPES);
        JsonNode page = client.spaces(access, pageToken, PAGE_SIZE);
        List<JsonNode> wanted = new ArrayList<>();

        for (JsonNode space : page.path("spaces")) {
            if (SPACE.matcher(space.path("name").asString("")).matches()) {
                wanted.add(space);
            }
        }

        List<SpaceSummary> spaces = new ArrayList<>(parallel(wanted, space -> summary(memberId, access, space)));
        spaces.sort(Comparator.comparing((SpaceSummary s) -> s.lastActiveTime() == null ? "" : s.lastActiveTime()).reversed());

        return new SpacePage(List.copyOf(spaces), ChatMessageParser.optional(page.path("nextPageToken").asString("")));
    }

    @Override
    public MessagePage messages(long memberId, String space, @Nullable String pageToken, @Nullable String thread) {
        String spaceName = resource(space, SPACE);
        String threadName = thread == null || thread.isBlank() ? null : resource(thread, THREAD);
        checkToken(pageToken);
        GoogleAccess access = access(memberId, MESSAGES_SCOPES);
        JsonNode page = client.messages(access, spaceName, pageToken, threadName, PAGE_SIZE);
        List<MessageView> out = new ArrayList<>();

        for (JsonNode node : page.path("messages")) {
            out.add(view(memberId, access, node));
        }

        out = parallel(out, message -> withOwnReactions(memberId, access, message));

        return new MessagePage(List.copyOf(out), ChatMessageParser.optional(page.path("nextPageToken").asString("")));
    }

    @Override
    public MessageView post(long memberId, String space, PostRequest request, List<UploadFile> files) {
        String spaceName = resource(space, SPACE);
        List<UploadFile> uploads = files == null ? List.of() : files;
        checkUploads(uploads);
        String text = uploads.isEmpty() || (request.text() != null && !request.text().isBlank())
            ? text(request.text()) : "";
        String thread = request.thread() == null || request.thread().isBlank() ? null : resource(request.thread(), THREAD);
        String quote = request.quote() == null || request.quote().isBlank() ? null : resource(request.quote(), MESSAGE);

        if ((thread != null && !thread.startsWith(spaceName + "/")) || (quote != null && !quote.startsWith(spaceName + "/"))) {
            throw ChatClientException.invalid("INVALID_ID", "The identifier is not valid");
        }

        GoogleAccess access = access(memberId, MESSAGES_SCOPES);
        List<JsonNode> refs = new ArrayList<>();

        for (UploadFile file : uploads) {
            refs.add(client.upload(access, spaceName, safeFilename(file.filename()), safeType(file.mimeType()), file.data()));
        }

        JsonNode created = createMessage(access, spaceName, text, thread, quote, refs);
        auditLog.record("CHAT_MESSAGE_SENT", AuditPayload.of("memberId", memberId));

        return ChatMessageParser.message(created, true);
    }

    private JsonNode createMessage(GoogleAccess access, String space, String text, @Nullable String thread,
                                   @Nullable String quote, List<JsonNode> refs) {
        if (quote == null) {
            return client.post(access, space, text, thread, null, refs);
        }

        try {
            JsonNode original = client.message(access, quote);
            String updated = original.path("lastUpdateTime").asString(original.path("createTime").asString(""));
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("name", quote);

            if (!updated.isEmpty()) {
                metadata.put("lastUpdateTime", updated);
            }

            return client.post(access, space, text, thread, metadata, refs);
        } catch (ChatClientException e) {
            if (e.getKind() != ChatClientException.Kind.INVALID && e.getKind() != ChatClientException.Kind.NOT_FOUND) {
                throw e;
            }

            log.info("Chat quote rejected ({}), sending without the quote", e.getCode());

            return client.post(access, space, text, thread, null, refs);
        }
    }

    private static void checkUploads(List<UploadFile> files) {
        if (files.size() > MAX_UPLOAD_FILES) {
            throw new ChatClientException(ChatClientException.Kind.TOO_LARGE, "CHAT_ATTACHMENT_TOO_LARGE",
                "Too many attachments");
        }

        long total = 0;

        for (UploadFile file : files) {
            if (file.data().length == 0) {
                throw ChatClientException.invalid("CHAT_ATTACHMENT_EMPTY", "The attachment is empty");
            }

            total += file.data().length;
        }

        if (total > MAX_UPLOAD_BYTES) {
            throw new ChatClientException(ChatClientException.Kind.TOO_LARGE, "CHAT_ATTACHMENT_TOO_LARGE",
                "The attachments are too large");
        }
    }

    static String safeFilename(@Nullable String value) {
        String name = value == null ? "" : value;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1)
            .replaceAll("\\p{Cntrl}", "").strip();

        if (name.length() > 200) {
            name = name.substring(0, 200);
        }

        return name.isEmpty() ? "attachment" : name;
    }

    static String safeType(@Nullable String value) {
        try {
            MediaType type = MediaType.parseMediaType(value == null ? "" : value.split(";", 2)[0].strip());

            return type.isWildcardType() || type.isWildcardSubtype()
                ? MediaType.APPLICATION_OCTET_STREAM_VALUE : type.getType() + "/" + type.getSubtype();
        } catch (RuntimeException e) {
            return MediaType.APPLICATION_OCTET_STREAM_VALUE;
        }
    }

    @Override
    public MessageView edit(long memberId, String message, String text) {
        String name = resource(message, MESSAGE);
        String body = text(text);
        GoogleAccess access = access(memberId, MESSAGES_SCOPES);

        return ChatMessageParser.message(client.edit(access, name, body), true);
    }

    @Override
    public void delete(long memberId, String message) {
        String name = resource(message, MESSAGE);
        client.delete(access(memberId, MESSAGES_SCOPES), name);
    }

    @Override
    public void addReaction(long memberId, String message, String emoji) {
        String name = resource(message, MESSAGE);
        String unicode = emoji(emoji);
        GoogleAccess access = access(memberId, MESSAGES_SCOPES);
        JsonNode created;

        try {
            created = client.addReaction(access, name, unicode);
        } catch (ChatClientException e) {
            if (!"CHAT_CONFLICT".equals(e.getCode())) {
                throw e;
            }

            removeOwn(memberId, access, name, unicode);

            return;
        }

        String user = created.path("user").path("name").asString("");

        if (!user.isEmpty()) {
            selves.put(memberId, user);
        }
    }

    @Override
    public void removeReaction(long memberId, String message, String emoji) {
        String name = resource(message, MESSAGE);
        String unicode = emoji(emoji);
        removeOwn(memberId, access(memberId, MESSAGES_SCOPES), name, unicode);
    }

    @Override
    public List<ReactionDetail> reactions(long memberId, String message) {
        String name = resource(message, MESSAGE);
        GoogleAccess access = access(memberId, MESSAGES_SCOPES);
        String self = self(memberId, access);
        Map<String, List<ReactionUser>> users = new LinkedHashMap<>();
        Set<String> mine = new LinkedHashSet<>();

        for (JsonNode reaction : client.reactions(access, name, null, null).path("reactions")) {
            String unicode = reaction.path("emoji").path("unicode").asString("");
            JsonNode user = reaction.path("user");

            if (unicode.isEmpty()) {
                continue;
            }

            boolean own = ownReaction(access, self, user);

            users.computeIfAbsent(unicode, key -> new ArrayList<>()).add(new ReactionUser(
                user.path("name").asString(""), user.path("displayName").asString(""), own));

            if (own) {
                mine.add(unicode);
            }
        }

        List<ReactionDetail> out = new ArrayList<>();

        for (Map.Entry<String, List<ReactionUser>> entry : users.entrySet()) {
            out.add(new ReactionDetail(entry.getKey(), entry.getValue().size(), mine.contains(entry.getKey()),
                List.copyOf(entry.getValue())));
        }

        return List.copyOf(out);
    }

    private MessageView withOwnReactions(long memberId, GoogleAccess access, MessageView message) {
        if (message.reactions().isEmpty()) {
            return message;
        }

        String signature = message.name() + '|' + message.reactions().stream()
            .map(item -> item.emoji() + ':' + item.count()).sorted().toList();
        Key key = new Key(memberId, signature);
        Set<String> mine = ownReactions.getIfPresent(key);

        if (mine == null) {
            try {
                mine = reactions(memberId, message.name()).stream()
                    .filter(ReactionDetail::mine).map(ReactionDetail::emoji).collect(Collectors.toSet());
                ownReactions.put(key, mine);
            } catch (ChatClientException e) {
                log.warn("Chat reactions lookup failed: {}", e.getCode());

                return message;
            }
        }

        Set<String> own = mine;

        return new MessageView(message.name(), message.sender(), message.text(), message.formattedText(),
            message.createTime(), message.lastUpdateTime(), message.thread(), message.threadReply(), message.mine(),
            message.quotedMessage(), message.attachments(),
            message.reactions().stream()
                .map(item -> new ReactionSummary(item.emoji(), item.count(), own.contains(item.emoji()))).toList());
    }

    private static boolean ownReaction(GoogleAccess access, @Nullable String self, JsonNode user) {
        return access.email().equalsIgnoreCase(user.path("email").asString(""))
            || (self != null && self.equals(user.path("name").asString("")));
    }

    private void removeOwn(long memberId, GoogleAccess access, String name, String unicode) {
        String self = self(memberId, access);

        for (JsonNode reaction : client.reactions(access, name, unicode, self).path("reactions")) {
            JsonNode user = reaction.path("user");
            String reactionName = reaction.path("name").asString("");
            boolean mine = ownReaction(access, self, user);

            if (mine && reactionName.startsWith(name + "/reactions/")
                && MEDIA.matcher(reactionName).matches()) {
                client.deleteReaction(access, reactionName);

                return;
            }
        }

        log.warn("Own reaction not found for removal");

        throw ChatClientException.notFound();
    }

    @Override
    public void markRead(long memberId, String space) {
        String name = resource(space, SPACE);
        client.markRead(access(memberId, READ_SCOPES), name, Instant.now().toString());
        unreadMarks.invalidate(new Key(memberId, name));
    }

    @Override
    public DirectResult direct(long memberId, String email) {
        if (email == null || !EMAIL.matcher(email.strip()).matches()) {
            throw ChatClientException.invalid("INVALID_EMAIL", "The address is not valid");
        }

        String address = email.strip();
        GoogleAccess access = access(memberId, SETUP_SCOPES);
        JsonNode space;

        try {
            space = client.findDirect(access, address);
        } catch (ChatClientException e) {
            if (e.getKind() != ChatClientException.Kind.NOT_FOUND) {
                throw e;
            }

            space = client.setupDirect(access, address);
        }

        String name = space.path("name").asString("");

        if (!SPACE.matcher(name).matches()) {
            throw ChatClientException.upstream();
        }

        return new DirectResult(name);
    }

    @Override
    public AttachmentContent attachment(long memberId, String attachment) {
        String name = resource(attachment, ATTACHMENT);
        String messageName = name.substring(0, name.indexOf("/attachments/"));
        GoogleAccess access = access(memberId, MESSAGES_SCOPES);

        for (JsonNode item : client.message(access, messageName).path("attachment")) {
            if (!name.equals(item.path("name").asString(""))) {
                continue;
            }

            String resourceName = item.path("attachmentDataRef").path("resourceName").asString("");

            if (!"UPLOADED_CONTENT".equals(item.path("source").asString("UPLOADED_CONTENT")) || resourceName.isEmpty()
                || resourceName.contains("..") || !MEDIA.matcher(resourceName).matches()) {
                throw ChatClientException.invalid("CHAT_ATTACHMENT_UNSUPPORTED", "The attachment cannot be downloaded");
            }

            byte[] data = client.download(access, resourceName);
            String filename = item.path("contentName").asString("attachment");
            String type = item.path("contentType").asString("application/octet-stream");

            return new AttachmentContent(filename.isEmpty() ? "attachment" : filename, type, data);
        }

        throw ChatClientException.notFound();
    }

    private SpaceSummary summary(long memberId, GoogleAccess access, JsonNode space) {
        String name = space.path("name").asString();
        SpaceType type = ChatMessageParser.spaceType(space);
        String lastActive = space.path("lastActiveTime").asString("");
        String displayName = space.path("displayName").asString("");

        if (displayName.isEmpty() && type != SpaceType.SPACE) {
            displayName = peers(memberId, access, name);
        }

        return new SpaceSummary(name, displayName, type, ChatMessageParser.optional(lastActive),
            unread(memberId, access, name, lastActive));
    }

    private boolean unread(long memberId, GoogleAccess access, String space, String lastActive) {
        if (lastActive.isEmpty()) {
            return false;
        }

        Key key = new Key(memberId, space);
        UnreadMark mark = unreadMarks.getIfPresent(key);

        if (mark != null && mark.lastActive().equals(lastActive)) {
            return mark.unread();
        }

        boolean fresh = fetchUnread(key, access, space, lastActive);
        unreadMarks.put(key, new UnreadMark(lastActive, fresh));

        return fresh;
    }

    private boolean fetchUnread(Key key, GoogleAccess access, String space, String lastActive) {
        JsonNode state;
        if (denied.getIfPresent(key) != null) {
            return false;
        }

        try {
            state = client.readState(access, space);
        } catch (ChatClientException e) {
            if (e.getKind() == ChatClientException.Kind.GRANT_REQUIRED) {
                throw e;
            }

            if (e.getKind() == ChatClientException.Kind.FORBIDDEN) {
                denied.put(key, Boolean.TRUE);
            }

            return false;
        }

        String lastRead = state.path("lastReadTime").asString("");

        if (lastRead.isEmpty()) {
            return false;
        }

        try {
            return Instant.parse(lastActive).isAfter(Instant.parse(lastRead));
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    private String peers(long memberId, GoogleAccess access, String space) {
        Key key = new Key(memberId, space);
        String cached = names.getIfPresent(key);

        if (cached != null) {
            return cached;
        }

        Set<String> display = new LinkedHashSet<>();
        JsonNode members;

        try {
            members = client.members(access, space);
        } catch (ChatClientException e) {
            if (e.getKind() == ChatClientException.Kind.GRANT_REQUIRED) {
                throw e;
            }

            if (e.getKind() == ChatClientException.Kind.FORBIDDEN) {
                names.put(key, "");
            }

            return "";
        }

        for (JsonNode membership : members.path("memberships")) {
            JsonNode member = membership.path("member");
            String email = member.path("email").asString("");

            if (!email.isEmpty() && email.equalsIgnoreCase(access.email())) {
                String self = member.path("name").asString("");

                if (!self.isEmpty()) {
                    selves.put(memberId, self);
                }

                continue;
            }

            String name = member.path("displayName").asString("");

            if (!name.isEmpty() && display.size() < 5) {
                display.add(name);
            }
        }

        String joined = String.join(", ", display);
        names.put(key, joined);

        return joined;
    }

    private MessageView view(long memberId, GoogleAccess access, JsonNode node) {
        String email = ChatMessageParser.senderEmail(node);
        String sender = ChatMessageParser.senderName(node);
        String self = self(memberId, access);
        boolean mine = access.email().equalsIgnoreCase(email) && !email.isEmpty();

        if (mine && !sender.isEmpty()) {
            selves.put(memberId, sender);
        } else if (self != null && self.equals(sender)) {
            mine = true;
        }

        return ChatMessageParser.message(node, mine);
    }

    private @Nullable String self(long memberId, GoogleAccess access) {
        if (!access.subject().isBlank() && access.subject().matches("[0-9A-Za-z_-]{1,128}")) {
            return "users/" + access.subject();
        }

        return selves.getIfPresent(memberId);
    }

    private GoogleAccess access(long memberId, Set<String> scopes) {
        return tokens.access(memberId, scopes).orElseThrow(ChatClientException::grantRequired);
    }

    private static String resource(String ref, Pattern pattern) {
        String name = ref.replace('~', '/');

        if (!pattern.matcher(name).matches()) {
            throw ChatClientException.invalid("INVALID_ID", "The identifier is not valid");
        }

        return name;
    }

    private static void checkToken(@Nullable String pageToken) {
        if (pageToken != null && !pageToken.isEmpty() && !PAGE_TOKEN.matcher(pageToken).matches()) {
            throw ChatClientException.invalid("INVALID_PAGE_TOKEN", "The page token is not valid");
        }
    }

    private static String text(@Nullable String value) {
        if (value == null || value.isBlank()) {
            throw ChatClientException.invalid("EMPTY_TEXT", "The message is empty");
        }

        if (value.getBytes(StandardCharsets.UTF_8).length > MAX_TEXT_BYTES) {
            throw ChatClientException.invalid("TEXT_TOO_LONG", "The message is too long");
        }

        return value;
    }

    private static String emoji(@Nullable String value) {
        if (value == null || value.isBlank() || value.length() > 64) {
            throw ChatClientException.invalid("INVALID_EMOJI", "The emoji is not valid");
        }

        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);

            if (c == '"' || c == '\\' || Character.isISOControl(c)) {
                throw ChatClientException.invalid("INVALID_EMOJI", "The emoji is not valid");
            }
        }

        return value;
    }

    private static <I, O> List<O> parallel(List<I> items, java.util.function.Function<I, O> task) {
        if (items.size() <= 1) {
            return items.stream().map(task).toList();
        }

        Semaphore permits = new Semaphore(CHAT_CONCURRENCY);

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<O>> futures = new ArrayList<>();

            for (I item : items) {
                futures.add(executor.submit(() -> {
                    permits.acquire();

                    try {
                        return task.apply(item);
                    } finally {
                        permits.release();
                    }
                }));
            }

            List<O> out = new ArrayList<>();

            for (Future<O> future : futures) {
                out.add(future.get());
            }

            return out;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof ChatClientException c) {
                throw c;
            }

            throw ChatClientException.upstream();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ChatClientException.upstream();
        }
    }
}
