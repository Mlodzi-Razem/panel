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

package org.mlodzirazem.panel.services.panelapi.community.impl;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.community.ChatCard;
import org.mlodzirazem.panel.services.panelapi.community.ChatMessage;
import org.mlodzirazem.panel.services.panelapi.community.ChatMessagesPage;
import org.mlodzirazem.panel.services.panelapi.community.ChatMode;
import org.mlodzirazem.panel.services.panelapi.community.ChatReply;
import org.mlodzirazem.panel.services.panelapi.community.ChatSpaceClient;
import org.mlodzirazem.panel.services.panelapi.community.ChatSpaceInfo;
import org.mlodzirazem.panel.services.panelapi.community.ChatThread;
import org.mlodzirazem.panel.services.panelapi.community.CommunityBackendException;
import org.mlodzirazem.panel.services.panelapi.community.CommunityProperties;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Google Chat API v1. Reads {@code spaces.messages.list} (the last {@value #WINDOW_DAYS} days for the feed, the whole
 * history for the import), groups messages into threads by {@code thread.name} (a message with {@code threadReply} is
 * a reply, the rest start threads; reactions come from {@code emojiReactionSummaries}), checks a space with
 * {@code spaces.get} and writes {@code spaces.messages.create} with
 * {@code messageReplyOption=REPLY_MESSAGE_FALLBACK_TO_NEW_THREAD}. Without a delegated user the calls are made as the
 * Chat app ({@code chat.bot} scope) and the Panel signs the post with the author's label; with one they are made as
 * that user ({@code chat.messages} scope). HTTP 403, 404 and 410 mean the space is gone for the Panel
 * ({@link CommunityBackendException#isGone()}); everything else is a transient failure.
 */
@Slf4j
final class GoogleChatSpaceClient implements ChatSpaceClient {
    static final String SCOPE_APP = "https://www.googleapis.com/auth/chat.bot";
    static final String SCOPE_USER = "https://www.googleapis.com/auth/chat.messages";
    private static final int WINDOW_DAYS = 60;
    private static final int PAGE_SIZE = 100;
    private static final int HISTORY_PAGE_SIZE = 1000;
    private static final int MAX_PAGES = 3;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final CommunityProperties properties;
    private final GoogleAccessTokens tokens;
    private final RestClient rest;
    private final Clock clock;

    GoogleChatSpaceClient(CommunityProperties properties, GoogleAccessTokens tokens, RestClient rest, Clock clock) {
        this.properties = properties;
        this.tokens = tokens;
        this.rest = rest;
        this.clock = clock;
    }

    @Override
    public ChatMode mode() {
        return ChatMode.GOOGLE;
    }

    @Override
    public ChatSpaceInfo space(String spaceName) {
        JsonNode body = call(() -> rest.get()
            .uri(b -> b.scheme("https").host("chat.googleapis.com").path("/v1/spaces/{space}")
                .build(CommunityProperties.spaceId(spaceName)))
            .header("Authorization", "Bearer " + tokens.bearer(scope()))
            .retrieve().body(String.class));

        return new ChatSpaceInfo(body.path("name").asString(spaceName), body.path("displayName").asString(null));
    }

    @Override
    public List<ChatThread> listThreads(String spaceName, int limit) {
        String since = clock.instant().minus(Duration.ofDays(WINDOW_DAYS)).toString();
        List<JsonNode> messages = new ArrayList<>();
        String pageToken = null;

        for (int page = 0; page < MAX_PAGES; page++) {
            String token = pageToken;
            JsonNode body = call(() -> rest.get()
                .uri(b -> {
                    var uri = b.scheme("https").host("chat.googleapis.com").path("/v1/spaces/{space}/messages")
                        .queryParam("pageSize", PAGE_SIZE)
                        .queryParam("orderBy", "createTime desc")
                        .queryParam("filter", "createTime > \"" + since + "\"");

                    if (token != null) {
                        uri.queryParam("pageToken", token);
                    }

                    return uri.build(CommunityProperties.spaceId(spaceName));
                })
                .header("Authorization", "Bearer " + tokens.bearer(scope()))
                .retrieve().body(String.class));

            body.path("messages").forEach(messages::add);
            pageToken = body.path("nextPageToken").asString("");

            if (pageToken.isEmpty()) {
                break;
            }
        }

        return group(messages).stream()
            .sorted(Comparator.comparing(ChatThread::lastActivityAt).reversed())
            .limit(limit)
            .toList();
    }

    @Override
    public ChatMessagesPage listAllMessages(String spaceName, @Nullable String pageToken) {
        JsonNode body = call(() -> rest.get()
            .uri(b -> {
                var uri = b.scheme("https").host("chat.googleapis.com").path("/v1/spaces/{space}/messages")
                    .queryParam("pageSize", HISTORY_PAGE_SIZE)
                    .queryParam("orderBy", "createTime asc");

                if (pageToken != null && !pageToken.isEmpty()) {
                    uri.queryParam("pageToken", pageToken);
                }

                return uri.build(CommunityProperties.spaceId(spaceName));
            })
            .header("Authorization", "Bearer " + tokens.bearer(scope()))
            .retrieve().body(String.class));

        List<ChatMessage> messages = new ArrayList<>();
        body.path("messages").forEach(m -> messages.add(toMessage(m)));
        String next = body.path("nextPageToken").asString("");

        return new ChatMessagesPage(messages, next.isEmpty() ? null : next);
    }

    @Override
    public ChatThread createThread(String spaceName, String text) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("text", text);
        request.put("thread", Map.of("threadKey", "panel-" + UUID.randomUUID()));

        JsonNode created = call(() -> rest.post()
            .uri(b -> b.scheme("https").host("chat.googleapis.com").path("/v1/spaces/{space}/messages")
                .queryParam("messageReplyOption", "REPLY_MESSAGE_FALLBACK_TO_NEW_THREAD")
                .build(CommunityProperties.spaceId(spaceName)))
            .header("Authorization", "Bearer " + tokens.bearer(scope()))
            .contentType(MediaType.APPLICATION_JSON)
            .body(request)
            .retrieve().body(String.class));

        List<ChatThread> threads = group(List.of(created));

        if (threads.isEmpty()) {
            throw new CommunityBackendException("CHAT_BAD_RESPONSE");
        }

        return threads.getFirst();
    }

    @Override
    public String directSpace(String userEmail) {
        if (tokens.delegated()) {
            // a delegated user would make the direct message come from that user, not from the app
            throw new CommunityBackendException("CHAT_DM_NEEDS_APP_AUTH");
        }

        String member = "users/" + userEmail;

        try {
            JsonNode found = call(() -> rest.get()
                .uri(b -> b.scheme("https").host("chat.googleapis.com").path("/v1/spaces:findDirectMessage")
                    .queryParam("name", member).build())
                .header("Authorization", "Bearer " + tokens.bearer(SCOPE_APP))
                .retrieve().body(String.class));
            String name = found.path("name").asString("");

            if (!name.isEmpty()) {
                return name;
            }
        } catch (CommunityBackendException e) {
            if (!e.isGone()) {
                throw e;
            }
            // 404: no direct message yet, set one up below
        }

        Map<String, Object> request = Map.of(
            "space", Map.of("spaceType", "DIRECT_MESSAGE"),
            "memberships", List.of(Map.of("member", Map.of("name", member, "type", "HUMAN"))));
        JsonNode created = call(() -> rest.post()
            .uri(b -> b.scheme("https").host("chat.googleapis.com").path("/v1/spaces:setup").build())
            .header("Authorization", "Bearer " + tokens.bearer(SCOPE_APP))
            .contentType(MediaType.APPLICATION_JSON)
            .body(request)
            .retrieve().body(String.class));
        String name = created.path("name").asString("");

        if (name.isEmpty()) {
            throw new CommunityBackendException("CHAT_BAD_RESPONSE");
        }

        return name;
    }

    @Override
    public void sendCard(String spaceName, ChatCard card) {
        Map<String, Object> button = Map.of("text", card.buttonLabel(),
            "onClick", Map.of("openLink", Map.of("url", card.url())));
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("text", card.title());
        request.put("cardsV2", List.of(Map.of("cardId", card.cardId(), "card", Map.of(
            "sections", List.of(Map.of("widgets", List.of(Map.of("buttonList", Map.of("buttons", List.of(button))))))))));

        try {
            call(() -> rest.post()
                .uri(b -> b.scheme("https").host("chat.googleapis.com").path("/v1/spaces/{space}/messages")
                    .queryParam("messageId", "client-" + card.cardId())
                    .build(CommunityProperties.spaceId(spaceName)))
                .header("Authorization", "Bearer " + tokens.bearer(SCOPE_APP))
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve().body(String.class));
        } catch (CommunityBackendException e) {
            if (e.code().equals("CHAT_HTTP_409")) {
                return; // the same message id: already posted
            }

            throw e;
        }
    }

    @Override
    public String threadUrl(String spaceName, String threadName) {
        return properties.threadUrl(spaceName, threadName);
    }

    @Override
    public String spaceUrl(String spaceName) {
        return properties.spaceUrl(spaceName);
    }

    static ChatMessage toMessage(JsonNode m) {
        return new ChatMessage(m.path("name").asString(""), m.path("thread").path("name").asString(""),
            m.path("threadReply").asBoolean(false), m.path("text").asString(""), sender(m),
            time(m.path("createTime").asString("")), reactions(m));
    }

    /** Groups Chat messages into threads; the oldest non-reply message of a thread is its start. */
    static List<ChatThread> group(List<JsonNode> nodes) {
        Map<String, List<ChatMessage>> byThread = new LinkedHashMap<>();

        for (JsonNode node : nodes) {
            ChatMessage m = toMessage(node);

            if (!m.threadName().isEmpty()) {
                byThread.computeIfAbsent(m.threadName(), k -> new ArrayList<>()).add(m);
            }
        }

        List<ChatThread> result = new ArrayList<>();

        for (Map.Entry<String, List<ChatMessage>> entry : byThread.entrySet()) {
            List<ChatMessage> sorted = entry.getValue().stream().sorted(Comparator.comparing(ChatMessage::createdAt)).toList();
            ChatMessage start = sorted.stream().filter(m -> !m.threadReply()).findFirst().orElse(null);

            if (start == null) {
                // the start is older than the window: the replies alone are not a thread worth showing
                continue;
            }

            List<ChatReply> replies = sorted.stream().filter(m -> m != start)
                .map(m -> new ChatReply(m.name(), m.text(), m.senderName(), m.createdAt(), m.reactionCount()))
                .toList();

            result.add(new ChatThread(entry.getKey(), start.name(), start.text(), start.senderName(), start.createdAt(),
                start.reactionCount(), replies));
        }

        return result;
    }

    private static int reactions(JsonNode message) {
        int total = 0;

        for (JsonNode summary : message.path("emojiReactionSummaries")) {
            total += summary.path("reactionCount").asInt(0);
        }

        return total;
    }

    private static @Nullable String sender(JsonNode message) {
        JsonNode sender = message.path("sender");

        return sender.path("type").asString("").equals("BOT") ? null : sender.path("displayName").asString(null);
    }

    private static Instant time(String value) {
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException e) {
            return Instant.EPOCH;
        }
    }

    private String scope() {
        return tokens.delegated() ? SCOPE_USER : SCOPE_APP;
    }

    private static JsonNode call(Supplier<@Nullable String> request) {
        try {
            String body = request.get();

            return JSON.readTree(body == null ? "{}" : body);
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();

            throw new CommunityBackendException("CHAT_HTTP_" + status, status == 403 || status == 404 || status == 410);
        } catch (CommunityBackendException e) {
            throw e;
        } catch (RestClientException e) {
            throw new CommunityBackendException("CHAT_UNREACHABLE", e);
        } catch (RuntimeException e) {
            throw new CommunityBackendException("CHAT_BAD_RESPONSE", e);
        }
    }
}
