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

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.time.Instant;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

class GmailWatchClientTest {
    private static WireMockServer server;

    @BeforeAll
    static void start() {
        server = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        server.start();
    }

    @AfterAll
    static void stop() {
        server.stop();
    }

    private GmailWatchClient client() {
        return new GmailWatchClient(RestClient.builder().requestFactory(new org.springframework.http.client.SimpleClientHttpRequestFactory()).build(), "http://localhost:" + server.port());
    }

    @Test
    void watchReturnsHistoryAndExpiration() {
        server.stubFor(post(urlEqualTo("/gmail/v1/users/me/watch"))
            .withHeader("Authorization", equalTo("Bearer token-1"))
            .willReturn(okJson("{\"historyId\":\"42\",\"expiration\":\"1765000000000\"}")));

        GmailWatchClient.WatchResult result = client().watch("token-1", "projects/p/topics/gmail");

        assertThat(result.historyId()).isEqualTo(42L);
        assertThat(result.expiration()).isEqualTo(Instant.ofEpochMilli(1765000000000L));
    }

    @Test
    void inboxUnreadReadsMessagesUnread() {
        server.stubFor(get(urlEqualTo("/gmail/v1/users/me/labels/INBOX"))
            .withHeader("Authorization", equalTo("Bearer token-2"))
            .willReturn(okJson("{\"id\":\"INBOX\",\"messagesUnread\":7}")));

        assertThat(client().inboxUnread("token-2")).isEqualTo(7);
    }
}
