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

import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleAccess;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleScopes;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleUserTokens;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.core.error.InvalidInputException;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.community.TChatBinding;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.community.TCommunityBestAnswer;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.community.TCommunityBestAnswerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
@Transactional(noRollbackFor = ConflictException.class)
public class CommunityService {
    public static final int FEED_LIMIT = 40;
    private static final int REPLIES_SHOWN = 10;
    private static final int SIDEBAR_ITEMS = 5;
    private static final long SYNC_INTERVAL_MS = 15_000;

    private final ChatSpaceClient chat;
    private final ChatBindingService bindings;
    private final ChatArchive archive;
    private final TCommunityBestAnswerRepository bestAnswers;
    private final AuditLog auditLog;
    private final Clock clock;
    private final org.springframework.context.ApplicationEventPublisher events;
    private final GoogleUserTokens userTokens;
    private final Map<String, Long> lastSync = new ConcurrentHashMap<>();

    public static final List<String> REACTIONS = List.of("👍", "❤️", "😂", "🎉", "👀", "🙏");
    private static final java.util.regex.Pattern MESSAGE_NAME =
        java.util.regex.Pattern.compile("^spaces/[A-Za-z0-9_-]{1,100}/messages/[A-Za-z0-9_.-]{1,200}$");

    private static final java.util.regex.Pattern MENTION = java.util.regex.Pattern.compile("(?<![\\w.@])@([a-z0-9][a-z0-9._-]{1,63})");

    public CommunityFeed feed(CommunityTab tab, CommunityActor actor) {
        Optional<TChatBinding> found = bindings.kawiarnia();

        if (found.isEmpty()) {
            return new CommunityFeed("NOT_CONFIGURED", chat.mode(), null, false, false, "", List.of(), emptySidebar());
        }

        TChatBinding binding = found.get();
        String status = "OK";
        boolean google = binding.getProvider().equals(ChatBindingService.GOOGLE_CHAT);

        if (google) {
            if (binding.getState().equals(ChatBindingService.MISSING)) {
                status = "MISSING";
            } else if (chat.mode() == ChatMode.DISABLED) {
                status = "DISABLED";
            } else {
                Optional<GoogleAccess> access = userAccess(actor);

                if (chat.mode() != ChatMode.GOOGLE) {
                    if (claimSync(syncKey(binding))) {
                        try {
                            archive.syncThreads(binding, chat.listThreads(binding.getSpaceName(), FEED_LIMIT));
                            bindings.markSeen(binding);
                        } catch (CommunityBackendException e) {
                            releaseSync(syncKey(binding));

                            if (e.isGone()) {
                                bindings.markMissing(binding, e.code());
                                status = "MISSING";
                            } else {
                                status = "UNAVAILABLE";
                            }
                        }
                    }
                } else if (access.isEmpty()) {
                    status = "GRANT_REQUIRED";
                } else if (claimSync(syncKey(binding))) {
                    try {
                        archive.sync(binding, chat.windowAs(access.get().accessToken(), binding.getSpaceName(), FEED_LIMIT));
                        bindings.markSeen(binding);
                    } catch (CommunityBackendException e) {
                        releaseSync(syncKey(binding));
                        status = e.isGone() ? "NO_ACCESS" : "UNAVAILABLE";
                    }
                }
            }
        }

        List<CommunityThread> all = decodeAll(binding, actor);
        List<CommunityThread> shown = all.stream().filter(t -> tab.accepts(t.kind())).toList();
        boolean writable = status.equals("OK");
        String spaceUrl = google && binding.getSpaceName() != null ? chat.spaceUrl(binding.getSpaceName()) : "";

        return new CommunityFeed(status, chat.mode(),
            new CommunityFeed.Info(binding.getId(), binding.getProvider(), binding.getDisplayNameCached(), binding.getState(),
                binding.getDriveFolderUrl()),
            writable, writable, spaceUrl, shown, sidebar(all));
    }

    private static String syncKey(TChatBinding binding) {
        return binding.getId() + ":" + binding.getSpaceName();
    }

    private boolean claimSync(String key) {
        long now = clock.millis();
        boolean[] claimed = {false};

        lastSync.compute(key, (id, previous) -> {
            if (previous == null || now < previous || now - previous >= SYNC_INTERVAL_MS) {
                claimed[0] = true;

                return now;
            }

            return previous;
        });

        return claimed[0];
    }

    private void releaseSync(String key) {
        lastSync.remove(key);
    }

    public void react(CommunityActor actor, @Nullable String messageId, @Nullable String emoji) {
        TChatBinding binding = writable();

        if (!binding.getProvider().equals(ChatBindingService.GOOGLE_CHAT)) {
            throw new ConflictException("REACTIONS_IN_CHAT_ONLY", "Reactions are available for Google Chat spaces");
        }
        if (messageId == null || !messageId.startsWith(binding.getSpaceName() + "/messages/")
            || !MESSAGE_NAME.matcher(messageId).matches()) {
            throw new InvalidInputException("INVALID_VALUE", "Unknown message");
        }
        if (emoji == null || !REACTIONS.contains(emoji)) {
            throw new InvalidInputException("INVALID_VALUE", "Unsupported reaction");
        }

        GoogleAccess access = requireUserAccess(actor);

        try {
            chat.reactAs(access.accessToken(), googleUser(access), messageId, emoji);
            archive.sync(binding, chat.windowAs(access.accessToken(), binding.getSpaceName(), FEED_LIMIT));
        } catch (CommunityBackendException e) {
            throw new ConflictException(e.isGone() ? "COMMUNITY_NO_ACCESS" : "COMMUNITY_UNAVAILABLE",
                "The space did not accept the reaction (" + e.code() + ")");
        }

        auditLog.record("community :: react", AuditPayload.of("memberId", actor.memberId()).withFields(List.of("emoji")));
    }

    private static @Nullable String googleUser(GoogleAccess access) {
        return access.subject().matches("[0-9A-Za-z_-]{1,128}") ? "users/" + access.subject() : null;
    }

    private GoogleAccess requireUserAccess(CommunityActor actor) {
        return userAccess(actor).orElseThrow(() -> new ConflictException("GOOGLE_GRANT_REQUIRED",
            "Connect your Google account to write in Kawiarnia"));
    }

    private Optional<GoogleAccess> userAccess(CommunityActor actor) {
        if (chat.mode() != ChatMode.GOOGLE) {
            return Optional.empty();
        }

        return userTokens.access(actor.memberId(), Set.of(GoogleScopes.CHAT_MESSAGES));
    }

    public CommunityThread createThread(CommunityActor actor, @Nullable PostKind kind, @Nullable String topic,
                                        @Nullable String text, List<String> options) {
        if (kind == null || !kind.composable()) {
            throw new InvalidInputException("INVALID_VALUE", "Unknown post kind");
        }

        String body = text == null ? "" : text.strip();

        if (body.isEmpty() || body.length() > PostFormat.MAX_BODY) {
            throw new InvalidInputException("INVALID_VALUE", "The text is required (up to " + PostFormat.MAX_BODY + " characters)");
        }

        List<String> cleanOptions = options.stream().map(String::strip).filter(o -> !o.isEmpty()).toList();

        if (kind == PostKind.POLL ? cleanOptions.size() < 2 || cleanOptions.size() > PostFormat.MAX_OPTIONS
            || cleanOptions.stream().anyMatch(o -> o.length() > 100 || o.contains("\n")) : !cleanOptions.isEmpty()) {
            throw new InvalidInputException("INVALID_VALUE", "A poll needs 2-" + PostFormat.MAX_OPTIONS + " short options");
        }

        TChatBinding binding = writable();
        ChatThread created;

        if (binding.getProvider().equals(ChatBindingService.PANEL_NATIVE)) {
            created = archive.appendNative(binding, null, PostFormat.encode(kind, topic, body, cleanOptions, actor.label()),
                actor.memberId());
        } else {
            Optional<GoogleAccess> access = userAccess(actor);

            try {
                created = access.isPresent()
                    ? chat.createThreadAs(access.get().accessToken(), binding.getSpaceName(),
                        PostFormat.encode(kind, topic, body, cleanOptions, null))
                    : chat.createThread(binding.getSpaceName(), PostFormat.encode(kind, topic, body, cleanOptions, actor.label()));
            } catch (CommunityBackendException e) {
                if (e.isGone() && access.isEmpty()) {
                    bindings.markMissing(binding, e.code());
                    throw new ConflictException("COMMUNITY_SPACE_MISSING", "The space is gone; the community is read-only");
                }

                if (e.isGone()) {
                    throw new ConflictException("COMMUNITY_NO_ACCESS", "The space is not reachable for this account");
                }

                throw new ConflictException("COMMUNITY_UNAVAILABLE", "The space did not accept the post (" + e.code() + ")");
            }

            archive.syncThreads(binding, List.of(created));
            archive.upsert(binding, new ChatMessage(created.startMessageId(), created.id(), false, created.text(),
                created.senderName(), created.createdAt(), created.startReactions()), actor.memberId());
        }

        auditLog.record("community :: create-thread", AuditPayload.of("memberId", actor.memberId())
            .withId("bindingId", binding.getId()).withFields(List.of("kind", "text")));

        return decode(created, actor, Optional.of(actor.memberId()), Map.of(), binding);
    }

    public void reply(CommunityActor actor, String threadId, @Nullable String text) {
        TChatBinding binding = writable();
        String body = text == null ? "" : text.strip();

        if (body.isEmpty() || body.length() > PostFormat.MAX_BODY) {
            throw new InvalidInputException("INVALID_VALUE", "The text is required (up to " + PostFormat.MAX_BODY + " characters)");
        }
        if (!archive.hasThread(binding, threadId)) {
            throw new InvalidInputException("THREAD_NOT_FOUND", "The thread is not in this community");
        }

        if (binding.getProvider().equals(ChatBindingService.PANEL_NATIVE)) {
            archive.appendNative(binding, threadId, body + "\n\n— " + actor.label(), actor.memberId());
        } else {
            GoogleAccess access = requireUserAccess(actor);

            try {
                chat.replyAs(access.accessToken(), binding.getSpaceName(), threadId, body);
                archive.sync(binding, chat.windowAs(access.accessToken(), binding.getSpaceName(), FEED_LIMIT));
            } catch (CommunityBackendException e) {
                throw new ConflictException(e.isGone() ? "COMMUNITY_NO_ACCESS" : "COMMUNITY_UNAVAILABLE",
                    "The space did not accept the reply (" + e.code() + ")");
            }
        }

        java.util.Set<String> handles = new java.util.LinkedHashSet<>();
        java.util.regex.Matcher mention = MENTION.matcher(body.toLowerCase(java.util.Locale.ROOT));

        while (mention.find() && handles.size() < 10) {
            handles.add(mention.group(1));
        }

        if (!handles.isEmpty()) {
            events.publishEvent(new CommunityMention(actor.memberId(), threadId, handles));
        }

        auditLog.record("community :: reply", AuditPayload.of("memberId", actor.memberId()).withFields(List.of("text")));
    }

    public void markBestAnswer(CommunityActor actor, String threadId, String replyId) {
        TChatBinding binding = bindings.kawiarnia()
            .orElseThrow(() -> new ConflictException("COMMUNITY_NOT_CONFIGURED", "The community is not connected"));

        if (!archive.hasThread(binding, threadId)) {
            throw new InvalidInputException("THREAD_NOT_FOUND", "The thread is not in this community");
        }

        ChatArchive.Archived archived = archive.threadOf(binding, threadId);

        if (archived.thread().replies().stream().noneMatch(r -> r.id().equals(replyId))) {
            throw new InvalidInputException("REPLY_NOT_FOUND", "The reply is not in this thread");
        }
        if (PostFormat.decode(archived.thread().text()).kind() != PostKind.QUESTION) {
            throw new ConflictException("NOT_A_QUESTION", "Only a question has a best answer");
        }

        requireMarker(actor, archived);

        TCommunityBestAnswer mark = bestAnswers.findById(threadId).orElseGet(TCommunityBestAnswer::new);
        mark.setThreadId(threadId);
        mark.setReplyId(replyId);
        mark.setMarkedById(actor.memberId());
        mark.setMarkedAt(now());
        bestAnswers.saveAndFlush(mark);
        auditLog.record("community :: best-answer-mark", AuditPayload.of("memberId", actor.memberId()));
    }

    public void clearBestAnswer(CommunityActor actor, String threadId) {
        TChatBinding binding = bindings.kawiarnia()
            .orElseThrow(() -> new ConflictException("COMMUNITY_NOT_CONFIGURED", "The community is not connected"));

        if (!archive.hasThread(binding, threadId)) {
            return;
        }

        requireMarker(actor, archive.threadOf(binding, threadId));
        bestAnswers.findById(threadId).ifPresent(mark -> {
            bestAnswers.delete(mark);
            bestAnswers.flush();
            auditLog.record("community :: best-answer-clear", AuditPayload.of("memberId", actor.memberId()));
        });
    }

    public int anonymizeMember(long memberId) {
        int n = archive.anonymizeMember(memberId);

        if (n > 0) {
            auditLog.record("community :: anonymize-author", AuditPayload.of("memberId", memberId));
        }

        return n;
    }

    private TChatBinding writable() {
        TChatBinding binding = bindings.kawiarnia()
            .orElseThrow(() -> new ConflictException("COMMUNITY_NOT_CONFIGURED", "The community is not connected"));

        if (binding.getProvider().equals(ChatBindingService.GOOGLE_CHAT) && (binding.getState().equals(ChatBindingService.MISSING)
            || chat.mode() == ChatMode.DISABLED)) {
            throw new ConflictException("COMMUNITY_READ_ONLY", "The community is read-only: the space is not available");
        }

        return binding;
    }

    private static void requireMarker(CommunityActor actor, ChatArchive.Archived archived) {
        if (!canMark(actor, Optional.ofNullable(archived.authorMemberId()))) {
            throw new ForbiddenException("BEST_ANSWER_NOT_ALLOWED", "Only the author of the question or a moderator can mark it");
        }
    }

    private static boolean canMark(CommunityActor actor, Optional<Long> author) {
        return actor.moderator() || author.map(id -> id == actor.memberId()).orElse(false);
    }

    private List<CommunityThread> decodeAll(TChatBinding binding, CommunityActor actor) {
        List<ChatArchive.Archived> threads = archive.threads(binding);
        Map<String, TCommunityBestAnswer> marks = new HashMap<>();
        bestAnswers.findAllById(threads.stream().map(t -> t.thread().id()).toList()).forEach(m -> marks.put(m.getThreadId(), m));

        return threads.stream()
            .map(t -> decode(t.thread(), actor, Optional.ofNullable(t.authorMemberId()), marks, binding))
            .sorted(Comparator.comparing(CommunityThread::lastActivityAt).reversed())
            .limit(FEED_LIMIT)
            .toList();
    }

    private CommunityThread decode(ChatThread t, CommunityActor actor, Optional<Long> author,
                                   Map<String, TCommunityBestAnswer> marks, TChatBinding binding) {
        PostFormat.Decoded post = PostFormat.decode(t.text());
        TCommunityBestAnswer mark = marks.get(t.id());
        CommunityThread.BestAnswer best = null;
        List<CommunityThread.Reply> replies = new ArrayList<>();

        for (ChatReply r : t.replies()) {
            CommunityThread.Reply reply = new CommunityThread.Reply(r.id(), PostFormat.decode(r.text()).body(),
                authorLabel(r.text(), r.senderName()), r.createdAt(), r.reactionCount(), r.attachments(), r.reactions());

            if (mark != null && mark.getReplyId().equals(r.id())) {
                best = new CommunityThread.BestAnswer(r.id(), reply.text(), reply.authorLabel());
            }
            if (replies.size() < REPLIES_SHOWN) {
                replies.add(reply);
            }
        }

        boolean canMark = post.kind() == PostKind.QUESTION && canMark(actor, author);
        String url = binding.getSpaceName() == null ? "" : chat.threadUrl(binding.getSpaceName(), t.id());

        return new CommunityThread(t.id(), t.startMessageId(), post.kind(), post.topic(), post.body(), post.options(),
            authorLabel(t.text(), t.senderName()), t.createdAt(), t.lastActivityAt(), t.replyCount(), t.reactionCount(),
            best, canMark, replies, url, t.attachments(), t.reactions());
    }

    private static String authorLabel(String text, @Nullable String sender) {
        String signed = PostFormat.decode(text).authorLabel();

        return signed != null ? signed : sender != null && !sender.isBlank() ? sender : ChatArchive.ANONYMOUS_LABEL;
    }

    private static CommunityThread.Sidebar emptySidebar() {
        return new CommunityThread.Sidebar(List.of(), List.of());
    }

    private CommunityThread.Sidebar sidebar(List<CommunityThread> all) {
        Instant weekAgo = clock.instant().minus(Duration.ofDays(7));
        Map<String, Integer> topics = new HashMap<>();

        all.stream().filter(t -> t.topic() != null && t.lastActivityAt().isAfter(weekAgo))
            .forEach(t -> topics.merge(t.topic(), 1, Integer::sum));

        List<CommunityThread.TopicCount> topTopics = topics.entrySet().stream()
            .map(e -> new CommunityThread.TopicCount(e.getKey(), e.getValue()))
            .sorted(Comparator.comparingInt(CommunityThread.TopicCount::threads).reversed()
                .thenComparing(CommunityThread.TopicCount::topic))
            .limit(SIDEBAR_ITEMS)
            .toList();

        List<CommunityThread> unanswered = all.stream()
            .filter(t -> t.kind() == PostKind.QUESTION && t.replyCount() == 0 && t.bestAnswer() == null)
            .limit(SIDEBAR_ITEMS)
            .toList();

        return new CommunityThread.Sidebar(topTopics, unanswered);
    }

    private ZonedDateTime now() {
        return ZonedDateTime.now(clock).withZoneSameInstant(ZoneOffset.UTC);
    }
}
