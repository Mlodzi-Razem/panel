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

package org.mlodzirazem.panel.services.panelapi.mailbox.push;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Component
public class GmailWatchClient {
    static final String DEFAULT_URL = "https://gmail.googleapis.com";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RestClient restClient;
    private final String baseUrl;

    @Autowired
    GmailWatchClient() {
        this(RestClient.builder().requestFactory(timeouts()).build(), DEFAULT_URL);
    }

    GmailWatchClient(RestClient restClient, String baseUrl) {
        this.restClient = restClient;
        this.baseUrl = baseUrl;
    }

    public WatchResult watch(String accessToken, String topic) {
        String body = restClient.post()
            .uri(baseUrl + "/gmail/v1/users/me/watch")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
            .contentType(MediaType.APPLICATION_JSON)
            .body(Map.of(
                "topicName", topic,
                "labelIds", List.of("INBOX"),
                "labelFilterBehavior", "INCLUDE"))
            .retrieve()
            .body(String.class);

        JsonNode node = JSON.readTree(body);

        return new WatchResult(longField(node, "historyId"), Instant.ofEpochMilli(longField(node, "expiration")));
    }

    public int inboxUnread(String accessToken) {
        String body = restClient.get()
            .uri(baseUrl + "/gmail/v1/users/me/labels/INBOX")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
            .retrieve()
            .body(String.class);

        return Math.toIntExact(longField(JSON.readTree(body), "messagesUnread"));
    }

    private static long longField(JsonNode node, String name) {
        JsonNode value = node.path(name);

        if (value.isNumber()) {
            return value.longValue();
        }

        if (value.isString()) {
            return Long.parseLong(value.asString());
        }

        throw new IllegalStateException("Gmail response without " + name);
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(15));
        return factory;
    }

    public record WatchResult(long historyId, Instant expiration) {
    }
}
