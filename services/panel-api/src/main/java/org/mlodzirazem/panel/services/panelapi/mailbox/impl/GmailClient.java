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

package org.mlodzirazem.panel.services.panelapi.mailbox.impl;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleAccess;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

class GmailClient {
    static final int INLINE_SEND_LIMIT = 4 * 1024 * 1024;
    static final long[] THROTTLE_BACKOFF_MILLIS = {400, 1200};
    private static final String API = "/gmail/v1/users/me";
    private static final String UPLOAD = "/upload/gmail/v1/users/me";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String BOUNDARY = "panel_mailbox_boundary_7f3a91c2";

    private final RestClient restClient;
    private final String baseUrl;

    GmailClient(String baseUrl) {
        this(RestClient.builder().requestFactory(timeouts()).build(), baseUrl);
    }

    GmailClient(RestClient restClient, String baseUrl) {
        this.restClient = restClient;
        this.baseUrl = baseUrl;
    }

    JsonNode labels(GoogleAccess access) {
        return json(access, HttpMethod.GET, API + "/labels", List.of(), null);
    }

    JsonNode sendAs(GoogleAccess access) {
        return json(access, HttpMethod.GET, API + "/settings/sendAs", List.of(), null);
    }

    JsonNode label(GoogleAccess access, String id) {
        return json(access, HttpMethod.GET, API + "/labels/{id}", List.of(), null, id);
    }

    JsonNode threads(GoogleAccess access, @Nullable String label, @Nullable String query, @Nullable String pageToken,
                     int size) {
        List<String[]> params = new ArrayList<>();

        if (label != null && !label.isBlank()) {
            params.add(new String[]{"labelIds", label});

            if (label.equals("SPAM") || label.equals("TRASH")) {
                params.add(new String[]{"includeSpamTrash", "true"});
            }
        }

        if (query != null && !query.isBlank()) {
            params.add(new String[]{"q", query});
            params.add(new String[]{"includeSpamTrash", "true"});
        }

        if (pageToken != null && !pageToken.isBlank()) {
            params.add(new String[]{"pageToken", pageToken});
        }

        params.add(new String[]{"maxResults", Integer.toString(size)});

        return json(access, HttpMethod.GET, API + "/threads", params, null);
    }

    JsonNode threadMetadata(GoogleAccess access, String id) {
        List<String[]> params = new ArrayList<>();
        params.add(new String[]{"format", "metadata"});

        for (String header : List.of("From", "To", "Subject", "Date")) {
            params.add(new String[]{"metadataHeaders", header});
        }

        return json(access, HttpMethod.GET, API + "/threads/{id}", params, null, id);
    }

    JsonNode threadFull(GoogleAccess access, String id) {
        return json(access, HttpMethod.GET, API + "/threads/{id}", List.<String[]>of(new String[]{"format", "full"}), null, id);
    }

    JsonNode messageFull(GoogleAccess access, String id) {
        return json(access, HttpMethod.GET, API + "/messages/{id}", List.<String[]>of(new String[]{"format", "full"}), null, id);
    }

    void modifyThread(GoogleAccess access, String id, List<String> add, List<String> remove) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("addLabelIds", add);
        body.put("removeLabelIds", remove);
        json(access, HttpMethod.POST, API + "/threads/{id}/modify", List.of(), body, id);
    }

    void trash(GoogleAccess access, String id) {
        json(access, HttpMethod.POST, API + "/threads/{id}/trash", List.of(), Map.of(), id);
    }

    void untrash(GoogleAccess access, String id) {
        json(access, HttpMethod.POST, API + "/threads/{id}/untrash", List.of(), Map.of(), id);
    }

    byte[] attachment(GoogleAccess access, String messageId, String attachmentId) {
        JsonNode node = json(access, HttpMethod.GET, API + "/messages/{mid}/attachments/{aid}", List.of(), null,
            messageId, attachmentId);

        return decode(node.path("data").asString(""));
    }

    JsonNode send(GoogleAccess access, byte[] rfc822, @Nullable String threadId) {
        if (rfc822.length <= INLINE_SEND_LIMIT) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("raw", Base64.getUrlEncoder().withoutPadding().encodeToString(rfc822));

            if (threadId != null) {
                body.put("threadId", threadId);
            }

            return json(access, HttpMethod.POST, API + "/messages/send", List.of(), body);
        }

        Map<String, Object> metadata = new LinkedHashMap<>();

        if (threadId != null) {
            metadata.put("threadId", threadId);
        }

        return upload(access, HttpMethod.POST, UPLOAD + "/messages/send", metadata, rfc822);
    }

    JsonNode createDraft(GoogleAccess access, byte[] rfc822, @Nullable String threadId) {
        return draft(access, HttpMethod.POST, "/drafts", null, rfc822, threadId);
    }

    JsonNode updateDraft(GoogleAccess access, String draftId, byte[] rfc822, @Nullable String threadId) {
        return draft(access, HttpMethod.PUT, "/drafts/" + draftId, draftId, rfc822, threadId);
    }

    JsonNode drafts(GoogleAccess access, @Nullable String pageToken) {
        List<String[]> params = new ArrayList<>();
        params.add(new String[]{"maxResults", "100"});

        if (pageToken != null && !pageToken.isBlank()) {
            params.add(new String[]{"pageToken", pageToken});
        }

        return json(access, HttpMethod.GET, API + "/drafts", params, null);
    }

    void deleteDraft(GoogleAccess access, String draftId) {
        json(access, HttpMethod.DELETE, API + "/drafts/{id}", List.of(), null, draftId);
    }

    private JsonNode draft(GoogleAccess access, HttpMethod method, String path, @Nullable String draftId,
                           byte[] rfc822, @Nullable String threadId) {
        Map<String, Object> message = new LinkedHashMap<>();

        if (threadId != null) {
            message.put("threadId", threadId);
        }

        if (rfc822.length <= INLINE_SEND_LIMIT) {
            message.put("raw", Base64.getUrlEncoder().withoutPadding().encodeToString(rfc822));
            Map<String, Object> body = new LinkedHashMap<>();

            if (draftId != null) {
                body.put("id", draftId);
            }

            body.put("message", message);

            return draftId == null
                ? json(access, method, API + path, List.of(), body)
                : json(access, method, API + "/drafts/{id}", List.of(), body, draftId);
        }

        Map<String, Object> metadata = new LinkedHashMap<>();

        if (draftId != null) {
            metadata.put("id", draftId);
        }

        metadata.put("message", message);

        return upload(access, method, UPLOAD + path, metadata, rfc822);
    }

    private JsonNode upload(GoogleAccess access, HttpMethod method, String path, Map<String, Object> metadata,
                            byte[] rfc822) {
        byte[] head = ("--" + BOUNDARY + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"
            + JSON.writeValueAsString(metadata) + "\r\n--" + BOUNDARY + "\r\nContent-Type: message/rfc822\r\n\r\n")
            .getBytes(StandardCharsets.UTF_8);
        byte[] tail = ("\r\n--" + BOUNDARY + "--").getBytes(StandardCharsets.UTF_8);
        byte[] body = new byte[head.length + rfc822.length + tail.length];
        System.arraycopy(head, 0, body, 0, head.length);
        System.arraycopy(rfc822, 0, body, head.length, rfc822.length);
        System.arraycopy(tail, 0, body, head.length + rfc822.length, tail.length);

        try {
            String text = restClient.method(method)
                .uri(baseUrl + path + "?uploadType=multipart")
                .header("Authorization", "Bearer " + access.accessToken())
                .contentType(MediaType.parseMediaType("multipart/related; boundary=" + BOUNDARY))
                .body(body)
                .retrieve()
                .body(String.class);

            return parse(text);
        } catch (RestClientResponseException e) {
            throw map(e);
        } catch (RestClientException e) {
            throw upstream();
        }
    }

    private JsonNode json(GoogleAccess access, HttpMethod method, String path, List<String[]> params,
                          @Nullable Object body, Object... vars) {
        int attempt = 0;

        while (true) {
            try {
                return jsonOnce(access, method, path, params, body, vars);
            } catch (MailboxException e) {
                if (e.getKind() != MailboxException.Kind.THROTTLED || method != HttpMethod.GET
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
            throw upstream();
        }
    }

    private JsonNode jsonOnce(GoogleAccess access, HttpMethod method, String path, List<String[]> params,
                              @Nullable Object body, Object... vars) {
        StringBuilder template = new StringBuilder(baseUrl).append(path);
        List<Object> values = new ArrayList<>(List.of(vars));

        for (int i = 0; i < params.size(); i++) {
            template.append(i == 0 ? '?' : '&').append(params.get(i)[0]).append("={p").append(i).append('}');
        }

        Map<String, Object> named = new LinkedHashMap<>();
        String[] names = path.contains("{mid}") ? new String[]{"mid", "aid"} : new String[]{"id"};

        for (int i = 0; i < values.size(); i++) {
            named.put(names[i], values.get(i));
        }

        for (int i = 0; i < params.size(); i++) {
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
            throw map(e);
        } catch (ResourceAccessException e) {
            throw upstream();
        } catch (RestClientException e) {
            throw upstream();
        }
    }

    private static JsonNode parse(@Nullable String text) {
        if (text == null || text.isBlank()) {
            return JSON.createObjectNode();
        }

        try {
            return JSON.readTree(text);
        } catch (RuntimeException e) {
            throw upstream();
        }
    }

    static byte[] decode(String data) {
        return Base64.getUrlDecoder().decode(data.replace('+', '-').replace('/', '_'));
    }

    private static MailboxException map(RestClientResponseException e) {
        int status = e.getStatusCode().value();
        String reason = reason(e);

        if (status == 429 || (status == 403 && reason.toLowerCase().contains("ratelimit"))) {
            return new MailboxException(MailboxException.Kind.THROTTLED, "MAILBOX_THROTTLED", "Google rate limit reached");
        }

        if (status == 401 || status == 403) {
            return MailboxException.grantRequired();
        }

        if (status == 404) {
            return new MailboxException(MailboxException.Kind.NOT_FOUND, "MAILBOX_NOT_FOUND", "The item does not exist");
        }

        if (status == 400) {
            return MailboxException.invalid("MAILBOX_REJECTED", "Google rejected the request");
        }

        return upstream();
    }

    private static String reason(RestClientResponseException e) {
        try {
            JsonNode error = JSON.readTree(e.getResponseBodyAsString()).path("error");
            StringBuilder out = new StringBuilder(error.path("status").asString(""));

            for (JsonNode item : error.path("errors")) {
                out.append(' ').append(item.path("reason").asString(""));
            }

            return out.toString();
        } catch (RuntimeException ex) {
            return "";
        }
    }

    private static MailboxException upstream() {
        return new MailboxException(MailboxException.Kind.UPSTREAM, "MAILBOX_UPSTREAM", "Google is not reachable");
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(30));

        return factory;
    }
}
