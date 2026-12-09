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

package org.mlodzirazem.panel.services.panelapi.mailbox;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.api.v1.ApiTestSupport;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleAccess;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleUserTokens;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.Map;
import java.util.Optional;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.when;

class MailboxApiTest extends ApiTestSupport {
    private static final WireMockServer GMAIL = start();

    static final GoogleUserTokens MOCK_TOKENS = org.mockito.Mockito.mock(GoogleUserTokens.class);

    @org.springframework.boot.test.context.TestConfiguration
    static class Tokens {
        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
        GoogleUserTokens mailboxTestTokens() {
            return MOCK_TOKENS;
        }
    }

    GoogleUserTokens tokens = MOCK_TOKENS;

    TMember member;

    private static WireMockServer start() {
        WireMockServer server = new WireMockServer(options().dynamicPort());
        server.start();

        return server;
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("panel.mailbox.enabled", () -> "true");
        registry.add("panel.mailbox.gmail-base-url", () -> "http://localhost:" + GMAIL.port());
        registry.add("panel.mailbox.image-proxy-key", () -> "api-test-key");
    }

    @AfterAll
    static void stop() {
        GMAIL.stop();
    }

    @BeforeEach
    void setUp() {
        GMAIL.resetAll();
        org.mockito.Mockito.reset(MOCK_TOKENS);
        member = linked(newMember("Ola", "Poczta", "mazowieckie"));
        when(tokens.access(anyLong(), anySet())).thenReturn(Optional.empty());
    }

    private void connect() {
        when(tokens.access(anyLong(), anySet())).thenReturn(Optional.of(new GoogleAccess("tok", "ola@mlodzirazem.org")));
    }

    @Test
    void withoutAGrantEveryEndpointAsksForConsent() {
        assertThat(get(member, "/mailbox/labels").code()).isEqualTo("GOOGLE_GRANT_REQUIRED");
        assertThat(get(member, "/mailbox/labels").status()).isEqualTo(409);
        assertThat(get(member, "/mailbox/unread").status()).isEqualTo(409);
        assertThat(get(member, "/mailbox/threads").status()).isEqualTo(409);
        assertThat(post(member, "/mailbox/threads/t1/trash", Map.of()).status()).isEqualTo(409);
    }

    @Test
    void unreadReturnsTheInboxCount() {
        connect();
        GMAIL.stubFor(WireMock.get(urlPathEqualTo("/gmail/v1/users/me/labels/INBOX")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json").withBody("{\"threadsUnread\":3}")));

        Res res = get(member, "/mailbox/unread");

        assertThat(res.status()).isEqualTo(200);
        assertThat(res.body().path("inbox").asInt()).isEqualTo(3);
    }

    @Test
    void jsonSendReturnsIdAndThread() {
        connect();
        GMAIL.stubFor(WireMock.post(urlPathEqualTo("/gmail/v1/users/me/messages/send")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json").withBody("{\"id\":\"m1\",\"threadId\":\"t1\"}")));

        Res res = post(member, "/mailbox/send", Map.of("to", java.util.List.of("jan@example.org"), "subject", "Temat", "text", "Treść"));

        assertThat(res.status()).isEqualTo(200);
        assertThat(res.body().path("id").asString()).isEqualTo("m1");
        assertThat(res.body().path("threadId").asString()).isEqualTo("t1");
    }

    @Test
    void contactsComeFromTheMemberRegistry() {
        connect();
        var zofia = newMember("Zofia", "Katalogowa", "mazowieckie");
        jdbc.update("UPDATE members SET status = 'ACTIVE' WHERE id = ?", zofia.getId());

        Res res = get(member, "/mailbox/contacts?q=katalog");

        assertThat(res.status()).isEqualTo(200);
        assertThat(res.body().isArray()).isTrue();
        assertThat(res.body().size()).isEqualTo(1);
        assertThat(res.body().path(0).path("email").asString()).isEqualTo(zofia.getDomainEmail());
        assertThat(res.body().path(0).path("name").asString()).contains("Zofia");
        assertThat(get(member, "/mailbox/contacts?q=k").body().size()).isZero();
    }

    @Test
    void contactsIncludeOrganGroupAddresses() {
        connect();
        var board = board("mazowieckie");
        jdbc.update("UPDATE bodies SET email = 'zo-mazowieckie@example.org' WHERE id = ?", board.getId());
        jdbc.update("INSERT INTO body_linked_resources (body_id, kind, address, label) VALUES (?, 'SHARED_MAILBOX', 'skrzynka-zo@example.org', 'Skrzynka ZO')",
            board.getId());

        Res res = get(member, "/mailbox/contacts?q=zo");

        assertThat(res.status()).isEqualTo(200);
        java.util.List<String> emails = new java.util.ArrayList<>();
        res.body().forEach(item -> emails.add(item.path("email").asString()));
        assertThat(emails).contains("zo-mazowieckie@example.org", "skrzynka-zo@example.org");
    }

    @Test
    void sharedMailboxesAreTheAddressesOfOrgansWithAnActiveSeat() {
        connect();
        var board = board("mazowieckie");
        var other = board("slaskie");
        jdbc.update("UPDATE bodies SET email = 'zo-mazowieckie@example.org' WHERE id = ?", board.getId());
        jdbc.update("UPDATE bodies SET email = 'zo-slaskie@example.org' WHERE id = ?", other.getId());
        jdbc.update("INSERT INTO body_linked_resources (body_id, kind, address, label) VALUES (?, 'SHARED_MAILBOX', 'skrzynka-zo@example.org', 'Skrzynka ZO')",
            board.getId());
        jdbc.update("INSERT INTO body_linked_resources (body_id, kind, address) VALUES (?, 'DRIVE_FOLDER', 'https://drive.example.org/x')",
            board.getId());
        grant(member, board, "COORDINATOR");

        Res res = get(member, "/mailbox/shared");

        assertThat(res.status()).isEqualTo(200);
        java.util.List<String> addresses = new java.util.ArrayList<>();
        res.body().forEach(item -> addresses.add(item.path("address").asString()));
        assertThat(addresses).containsExactlyInAnyOrder("zo-mazowieckie@example.org", "skrzynka-zo@example.org");
    }

    @Test
    void throttlingBecomesServiceUnavailable() {
        connect();
        GMAIL.stubFor(WireMock.get(urlPathEqualTo("/gmail/v1/users/me/labels/INBOX")).willReturn(aResponse().withStatus(429)));

        Res res = get(member, "/mailbox/unread");

        assertThat(res.status()).isEqualTo(503);
        assertThat(res.code()).isEqualTo("MAILBOX_THROTTLED");
    }

    @Test
    void aThrottledReadIsRetried() {
        connect();
        GMAIL.stubFor(WireMock.get(urlPathEqualTo("/gmail/v1/users/me/labels/INBOX")).inScenario("throttle")
            .whenScenarioStateIs(Scenario.STARTED).willReturn(aResponse().withStatus(429)).willSetStateTo("open"));
        GMAIL.stubFor(WireMock.get(urlPathEqualTo("/gmail/v1/users/me/labels/INBOX")).inScenario("throttle")
            .whenScenarioStateIs("open").willReturn(aResponse()
                .withHeader("Content-Type", "application/json").withBody("{\"threadsUnread\":5}")));

        Res res = get(member, "/mailbox/unread");

        assertThat(res.status()).isEqualTo(200);
        assertThat(res.body().path("inbox").asInt()).isEqualTo(5);
    }

    @Test
    void imageProxyRejectsUnsignedAndInternalTargets() {
        connect();

        assertThat(get(member, "/mailbox/image?u=http%3A%2F%2F127.0.0.1%2Fx.png&s=bad").status()).isEqualTo(403);
        assertThat(get(member, "/mailbox/image").status()).isEqualTo(403);
    }

    @Test
    void invalidIdentifiersAreRejected() {
        connect();

        assertThat(post(member, "/mailbox/threads/a.b/trash", Map.of()).status()).isEqualTo(400);
    }
}
