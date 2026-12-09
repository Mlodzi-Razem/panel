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

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientException;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleAccess;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

@Slf4j
class ChatApiClient {
    private static final Pattern IDS = Pattern.compile("(spaces|messages|threads|attachments|reactions|users|media)/[^/?]+");
    static final long[] THROTTLE_BACKOFF_MILLIS = {400, 1200};
    static final int MAX_DOWNLOAD_BYTES = 25 * 1024 * 1024;
    private static final String API = "/v1";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RestClient restClient;
    private final String baseUrl;

    ChatApiClient(String baseUrl) {
        this(RestClient.builder().requestFactory(timeouts()).build(), baseUrl);
    }

    ChatApiClient(RestClient restClient, String baseUrl) {
        this.restClient = restClient;
        this.baseUrl = baseUrl;
    }

    JsonNode spaces(GoogleAccess access, @Nullable String pageToken, int size) {
        List<String[]> params = new ArrayList<>();
        params.add(new String[]{"pageSize", Integer.toString(size)});
        addToken(params, pageToken);

        return json(access, HttpMethod.GET, API + "/spaces", params, null);
    }

    JsonNode members(GoogleAccess access, String space) {
        List<String[]> params = new ArrayList<>();
        params.add(new String[]{"pageSize", "20"});
        params.add(new String[]{"filter", "member.type = \"HUMAN\""});

        return json(access, HttpMethod.GET, API + "/" + space + "/members", params, null);
    }

    JsonNode readState(GoogleAccess access, String space) {
        return json(access, HttpMethod.GET, API + "/users/me/" + space + "/spaceReadState", List.of(), null);
    }

    void markRead(GoogleAccess access, String space, String lastReadTime) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", "users/me/" + space + "/spaceReadState");
        body.put("lastReadTime", lastReadTime);
        json(access, HttpMethod.PATCH, API + "/users/me/" + space + "/spaceReadState",
            List.<String[]>of(new String[]{"updateMask", "lastReadTime"}), body);
    }

    JsonNode messages(GoogleAccess access, String space, @Nullable String pageToken, @Nullable String thread, int size) {
        List<String[]> params = new ArrayList<>();
        params.add(new String[]{"pageSize", Integer.toString(size)});
        params.add(new String[]{"orderBy", "createTime DESC"});
        addToken(params, pageToken);

        if (thread != null) {
            params.add(new String[]{"filter", "thread.name = " + thread});
        }

        return json(access, HttpMethod.GET, API + "/" + space + "/messages", params, null);
    }

    JsonNode message(GoogleAccess access, String name) {
        return json(access, HttpMethod.GET, API + "/" + name, List.of(), null);
    }

    JsonNode post(GoogleAccess access, String space, String text, @Nullable String thread,
                  @Nullable Map<String, Object> quote, List<JsonNode> attachments) {
        Map<String, Object> body = new LinkedHashMap<>();

        if (!text.isEmpty()) {
            body.put("text", text);
        }

        if (quote != null) {
            body.put("quotedMessageMetadata", quote);
        }

        if (!attachments.isEmpty()) {
            body.put("attachment", attachments.stream().map(ref -> Map.of("attachmentDataRef", ref)).toList());
        }

        List<String[]> params = new ArrayList<>();

        if (thread != null) {
            body.put("thread", Map.of("name", thread));
            params.add(new String[]{"messageReplyOption", "REPLY_MESSAGE_FALLBACK_TO_NEW_THREAD"});
        }

        return json(access, HttpMethod.POST, API + "/" + space + "/messages", params, body);
    }

    JsonNode upload(GoogleAccess access, String space, String filename, String mimeType, byte[] data) {
        String boundary = "panel" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length + 512);
        String path = "/upload" + API + "/" + space + "/attachments:upload";

        try {
            out.write(("--" + boundary + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"
                + JSON.writeValueAsString(Map.of("filename", filename)) + "\r\n--" + boundary + "\r\nContent-Type: "
                + mimeType + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            out.write(data);
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

            return parse(restClient.post()
                .uri(baseUrl + path + "?uploadType=multipart")
                .header("Authorization", "Bearer " + access.accessToken())
                .contentType(MediaType.parseMediaType("multipart/related; boundary=" + boundary))
                .body(out.toByteArray())
                .retrieve()
                .body(String.class)).path("attachmentDataRef");
        } catch (RestClientResponseException e) {
            throw map(HttpMethod.POST, path, e);
        } catch (RestClientException | IOException e) {
            log.warn("Chat API POST {} unreachable: {}", operation(path), e.getClass().getSimpleName());
            throw ChatClientException.upstream();
        }
    }

    JsonNode edit(GoogleAccess access, String message, String text) {
        return json(access, HttpMethod.PATCH, API + "/" + message,
            List.<String[]>of(new String[]{"updateMask", "text"}), Map.of("text", text));
    }

    void delete(GoogleAccess access, String message) {
        json(access, HttpMethod.DELETE, API + "/" + message, List.of(), null);
    }

    JsonNode addReaction(GoogleAccess access, String message, String emoji) {
        return json(access, HttpMethod.POST, API + "/" + message + "/reactions", List.of(),
            Map.of("emoji", Map.of("unicode", emoji)));
    }

    JsonNode reactions(GoogleAccess access, String message, @Nullable String emoji, @Nullable String user) {
        List<String[]> params = new ArrayList<>();
        params.add(new String[]{"pageSize", "200"});

        if (emoji != null) {
            params.add(new String[]{"filter", "emoji.unicode = \"" + emoji + "\""
                + (user == null ? "" : " AND user.name = \"" + user + "\"")});
        }

        return json(access, HttpMethod.GET, API + "/" + message + "/reactions", params, null);
    }

    void deleteReaction(GoogleAccess access, String reaction) {
        json(access, HttpMethod.DELETE, API + "/" + reaction, List.of(), null);
    }

    JsonNode findDirect(GoogleAccess access, String email) {
        return json(access, HttpMethod.GET, API + "/spaces:findDirectMessage",
            List.<String[]>of(new String[]{"name", "users/" + email}), null);
    }

    JsonNode setupDirect(GoogleAccess access, String email) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("space", Map.of("spaceType", "DIRECT_MESSAGE"));
        body.put("memberships", List.of(Map.of("member", Map.of("name", "users/" + email, "type", "HUMAN"))));

        return json(access, HttpMethod.POST, API + "/spaces:setup", List.of(), body);
    }

    byte[] download(GoogleAccess access, String resourceName) {
        try {
            byte[] data = restClient.get()
                .uri(baseUrl + API + "/media/" + resourceName + "?alt=media")
                .header("Authorization", "Bearer " + access.accessToken())
                .retrieve()
                .body(byte[].class);

            if (data == null) {
                return new byte[0];
            }

            if (data.length > MAX_DOWNLOAD_BYTES) {
                throw new ChatClientException(ChatClientException.Kind.TOO_LARGE, "CHAT_ATTACHMENT_TOO_LARGE",
                    "The attachment is too large");
            }

            return data;
        } catch (RestClientResponseException e) {
            throw map(HttpMethod.GET, API + "/media/" + resourceName, e);
        } catch (RestClientException e) {
            log.warn("Chat API GET media unreachable: {}", e.getClass().getSimpleName());
            throw ChatClientException.upstream();
        }
    }

    private static void addToken(List<String[]> params, @Nullable String pageToken) {
        if (pageToken != null && !pageToken.isBlank()) {
            params.add(new String[]{"pageToken", pageToken});
        }
    }

    private JsonNode json(GoogleAccess access, HttpMethod method, String path, List<String[]> params,
                          @Nullable Object body) {
        int attempt = 0;

        while (true) {
            try {
                return jsonOnce(access, method, path, params, body);
            } catch (ChatClientException e) {
                if (e.getKind() != ChatClientException.Kind.THROTTLED || method != HttpMethod.GET
                    || attempt >= THROTTLE_BACKOFF_MILLIS.length) {
                    throw e;
                }

                pause(THROTTLE_BACKOFF_MILLIS[attempt++]);
            }
        }
    }

    private void pause(long millis) {
        try {
            Thread.sleep(millis + ThreadLocalRandom.current().nextLong(millis / 2 + 1));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ChatClientException.upstream();
        }
    }

    private JsonNode jsonOnce(GoogleAccess access, HttpMethod method, String path, List<String[]> params,
                              @Nullable Object body) {
        StringBuilder template = new StringBuilder(baseUrl).append(path);
        Map<String, Object> named = new LinkedHashMap<>();

        for (int i = 0; i < params.size(); i++) {
            template.append(i == 0 ? '?' : '&').append(params.get(i)[0]).append("={p").append(i).append('}');
            named.put("p" + i, params.get(i)[1]);
        }

        try {
            RestClient.RequestBodySpec spec = restClient.method(method)
                .uri(template.toString(), named)
                .header("Authorization", "Bearer " + access.accessToken());

            if (body != null) {
                spec = spec.contentType(MediaType.APPLICATION_JSON).body(JSON.writeValueAsString(body));
            }

            return parse(spec.retrieve().body(String.class));
        } catch (RestClientResponseException e) {
            throw map(method, path, e);
        } catch (RestClientException e) {
            log.warn("Chat API {} {} unreachable: {}", method, operation(path), e.getClass().getSimpleName());
            throw ChatClientException.upstream();
        }
    }

    private static JsonNode parse(@Nullable String text) {
        if (text == null || text.isBlank()) {
            return JSON.createObjectNode();
        }

        try {
            return JSON.readTree(text);
        } catch (RuntimeException e) {
            throw ChatClientException.upstream();
        }
    }

    static String operation(String path) {
        return IDS.matcher(path).replaceAll("$1/*");
    }

    private static ChatClientException map(HttpMethod method, String path, RestClientResponseException e) {
        int status = e.getStatusCode().value();
        String reason = reason(e);

        if ((status != 404 && status != 409) || path.contains("/reactions")) {
            log.warn("Chat API {} {} failed: HTTP {} {}", method, operation(path), status, reason.strip());
        }

        if (status == 429 || reason.contains("resource_exhausted") || reason.contains("ratelimit")
            || (status == 403 && reason.contains("quota"))) {
            return ChatClientException.throttled();
        }

        if (status == 401 || (status == 403 && (reason.contains("scope") || reason.contains("insufficient")))) {
            return ChatClientException.grantRequired();
        }

        if (status == 403) {
            return new ChatClientException(ChatClientException.Kind.FORBIDDEN, "CHAT_FORBIDDEN", "Access to the item is denied");
        }

        if (status == 404) {
            return ChatClientException.notFound();
        }

        if (status == 409) {
            return ChatClientException.invalid("CHAT_CONFLICT", "The item already exists");
        }

        if (status == 400) {
            return ChatClientException.invalid("CHAT_REJECTED", "Google rejected the request");
        }

        return ChatClientException.upstream();
    }

    private static String reason(RestClientResponseException e) {
        try {
            JsonNode error = JSON.readTree(e.getResponseBodyAsString()).path("error");
            StringBuilder out = new StringBuilder(error.path("status").asString(""));

            for (JsonNode item : error.path("errors")) {
                out.append(' ').append(item.path("reason").asString(""));
            }

            for (JsonNode item : error.path("details")) {
                out.append(' ').append(item.path("reason").asString(""));
            }

            return out.toString().toLowerCase(Locale.ROOT);
        } catch (RuntimeException ex) {
            return "";
        }
    }

    private static JdkClientHttpRequestFactory timeouts() {
        HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(30));

        return factory;
    }
}
