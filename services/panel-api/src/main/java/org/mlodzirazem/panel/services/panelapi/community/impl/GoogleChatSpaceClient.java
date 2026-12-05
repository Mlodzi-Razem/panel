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
import org.mlodzirazem.panel.services.panelapi.community.ChatAttachment;
import org.mlodzirazem.panel.services.panelapi.community.ChatCard;
import org.mlodzirazem.panel.services.panelapi.community.ChatMessage;
import org.mlodzirazem.panel.services.panelapi.community.ChatMessagesPage;
import org.mlodzirazem.panel.services.panelapi.community.ChatMode;
import org.mlodzirazem.panel.services.panelapi.community.ChatReaction;
import org.mlodzirazem.panel.services.panelapi.community.ChatReply;
import org.mlodzirazem.panel.services.panelapi.community.ChatSpaceClient;
import org.mlodzirazem.panel.services.panelapi.community.ChatSpaceInfo;
import org.mlodzirazem.panel.services.panelapi.community.ChatThread;
import org.mlodzirazem.panel.services.panelapi.community.ChatWindow;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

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
    private final AccessTokenSource tokens;
    private final RestClient rest;
    private final Clock clock;

    GoogleChatSpaceClient(CommunityProperties properties, AccessTokenSource tokens, RestClient rest, Clock clock) {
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
        return spaceWith(() -> tokens.bearer(scope()), spaceName);
    }

    @Override
    public ChatSpaceInfo spaceAs(String bearer, String spaceName) {
        return spaceWith(() -> bearer, spaceName);
    }

    private ChatSpaceInfo spaceWith(Supplier<String> bearer, String spaceName) {
        JsonNode body = call(() -> rest.get()
            .uri(b -> b.scheme("https").host("chat.googleapis.com").path("/v1/spaces/{space}")
                .build(CommunityProperties.spaceId(spaceName)))
            .header("Authorization", "Bearer " + bearer.get())
            .retrieve().body(String.class));

        return new ChatSpaceInfo(body.path("name").asString(spaceName), body.path("displayName").asString(null));
    }

    @Override
    public List<ChatThread> listThreads(String spaceName, int limit) {
        return listThreadsWith(() -> tokens.bearer(scope()), spaceName, limit);
    }

    @Override
    public List<ChatThread> listThreadsAs(String bearer, String spaceName, int limit) {
        return listThreadsWith(() -> bearer, spaceName, limit);
    }

    @Override
    public ChatWindow windowAs(String bearer, String spaceName, int limit) {
        return windowWith(() -> bearer, spaceName, limit);
    }

    private List<ChatThread> listThreadsWith(Supplier<String> bearer, String spaceName, int limit) {
        return windowWith(bearer, spaceName, limit).threads();
    }

    private ChatWindow windowWith(Supplier<String> bearer, String spaceName, int limit) {
        Instant start = clock.instant().minus(Duration.ofDays(WINDOW_DAYS));
        String since = start.toString();
        List<JsonNode> messages = new ArrayList<>();
        String pageToken = "";

        for (int page = 0; page < MAX_PAGES; page++) {
            String token = pageToken;
            JsonNode body = call(() -> rest.get()
                .uri(b -> {
                    var uri = b.scheme("https").host("chat.googleapis.com").path("/v1/spaces/{space}/messages")
                        .queryParam("pageSize", PAGE_SIZE)
                        .queryParam("orderBy", "createTime desc")
                        .queryParam("filter", "createTime > \"" + since + "\"");

                    if (!token.isEmpty()) {
                        uri.queryParam("pageToken", token);
                    }

                    return uri.build(CommunityProperties.spaceId(spaceName));
                })
                .header("Authorization", "Bearer " + bearer.get())
                .retrieve().body(String.class));

            body.path("messages").forEach(messages::add);
            pageToken = body.path("nextPageToken").asString("");

            if (pageToken.isEmpty()) {
                break;
            }
        }

        Set<String> names = new HashSet<>();
        Instant oldest = null;

        for (JsonNode message : messages) {
            names.add(message.path("name").asString(""));
            Instant created = time(message.path("createTime").asString(""));

            if (oldest == null || created.isBefore(oldest)) {
                oldest = created;
            }
        }

        Instant covered = pageToken.isEmpty() ? start : oldest;
        List<ChatThread> threads = group(messages).stream()
            .sorted(Comparator.comparing(ChatThread::lastActivityAt).reversed())
            .limit(limit)
            .toList();

        return new ChatWindow(threads, names, covered);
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
        return createThreadWith(() -> tokens.bearer(scope()), spaceName, text);
    }

    @Override
    public ChatThread createThreadAs(String bearer, String spaceName, String text) {
        return createThreadWith(() -> bearer, spaceName, text);
    }

    @Override
    public void replyAs(String bearer, String spaceName, String threadName, String text) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("text", text);
        request.put("thread", Map.of("name", threadName));

        call(() -> rest.post()
            .uri(b -> b.scheme("https").host("chat.googleapis.com").path("/v1/spaces/{space}/messages")
                .queryParam("messageReplyOption", "REPLY_MESSAGE_FALLBACK_TO_NEW_THREAD")
                .build(CommunityProperties.spaceId(spaceName)))
            .header("Authorization", "Bearer " + bearer)
            .contentType(MediaType.APPLICATION_JSON)
            .body(request)
            .retrieve().body(String.class));
    }

    @Override
    public void reactAs(String bearer, @Nullable String user, String messageName, String emoji) {
        try {
            call(() -> rest.post()
                .uri("https://chat.googleapis.com/v1/" + messageName + "/reactions")
                .header("Authorization", "Bearer " + bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("emoji", Map.of("unicode", emoji)))
                .retrieve().body(String.class));
        } catch (CommunityBackendException e) {
            if (!e.code().equals("CHAT_HTTP_409")) {
                throw e;
            }

            if (user != null) {
                removeOwnReaction(bearer, user, messageName, emoji);
            }
        }
    }

    private void removeOwnReaction(String bearer, String user, String messageName, String emoji) {
        JsonNode found = call(() -> rest.get()
            .uri("https://chat.googleapis.com/v1/" + messageName + "/reactions?pageSize={size}&filter={filter}", 50,
                "emoji.unicode = \"" + emoji + "\" AND user.name = \"" + user + "\"")
            .header("Authorization", "Bearer " + bearer)
            .retrieve().body(String.class));

        for (JsonNode reaction : found.path("reactions")) {
            String name = reaction.path("name").asString("");

            if (name.startsWith(messageName + "/reactions/") && user.equals(reaction.path("user").path("name").asString(""))) {
                call(() -> rest.delete()
                    .uri("https://chat.googleapis.com/v1/" + name)
                    .header("Authorization", "Bearer " + bearer)
                    .retrieve().body(String.class));

                return;
            }
        }
    }

    private ChatThread createThreadWith(Supplier<String> bearer, String spaceName, String text) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("text", text);
        request.put("thread", Map.of("threadKey", "panel-" + UUID.randomUUID()));

        JsonNode created = call(() -> rest.post()
            .uri(b -> b.scheme("https").host("chat.googleapis.com").path("/v1/spaces/{space}/messages")
                .queryParam("messageReplyOption", "REPLY_MESSAGE_FALLBACK_TO_NEW_THREAD")
                .build(CommunityProperties.spaceId(spaceName)))
            .header("Authorization", "Bearer " + bearer.get())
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
                return;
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
            time(m.path("createTime").asString("")), reactions(m), attachments(m), reactionList(m));
    }

    private static List<ChatAttachment> attachments(JsonNode message) {
        List<ChatAttachment> out = new ArrayList<>();

        for (JsonNode item : message.path("attachment")) {
            String name = item.path("name").asString("");

            if (!name.isEmpty() && "UPLOADED_CONTENT".equals(item.path("source").asString("UPLOADED_CONTENT"))) {
                out.add(new ChatAttachment(name, item.path("contentName").asString(""),
                    item.path("contentType").asString("application/octet-stream")));
            }
        }

        return out;
    }

    private static List<ChatReaction> reactionList(JsonNode message) {
        List<ChatReaction> out = new ArrayList<>();

        for (JsonNode summary : message.path("emojiReactionSummaries")) {
            String emoji = summary.path("emoji").path("unicode").asString("");

            if (!emoji.isEmpty()) {
                out.add(new ChatReaction(emoji, summary.path("reactionCount").asInt(0)));
            }
        }

        return out;
    }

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
                continue;
            }

            List<ChatReply> replies = sorted.stream().filter(m -> m != start)
                .map(m -> new ChatReply(m.name(), m.text(), m.senderName(), m.createdAt(), m.reactionCount(),
                    m.attachments(), m.reactions()))
                .toList();

            result.add(new ChatThread(entry.getKey(), start.name(), start.text(), start.senderName(), start.createdAt(),
                start.reactionCount(), replies, start.attachments(), start.reactions()));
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

    private static String reason(RestClientResponseException e) {
        try {
            JsonNode error = JSON.readTree(e.getResponseBodyAsString()).path("error");
            StringBuilder out = new StringBuilder(error.path("status").asString(""));

            for (JsonNode item : error.path("details")) {
                out.append(' ').append(item.path("reason").asString(""));
            }

            return out.toString().strip();
        } catch (RuntimeException ex) {
            return "";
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

            if (status != 404 && status != 409) {
                log.warn("Kawiarnia Chat call failed: HTTP {} {}", status, reason(e));
            }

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
