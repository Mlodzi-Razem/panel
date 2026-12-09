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

package org.mlodzirazem.panel.services.panelapi.chatclient;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.api.v1.ApiTestSupport;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleAccess;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleUserTokens;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.Mockito.when;

class ChatApiTest extends ApiTestSupport {
    private static final WireMockServer CHAT = start();

    static final GoogleUserTokens MOCK_TOKENS = org.mockito.Mockito.mock(GoogleUserTokens.class);

    @org.springframework.boot.test.context.TestConfiguration
    static class Tokens {
        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
        GoogleUserTokens chatTestTokens() {
            return MOCK_TOKENS;
        }
    }

    TMember member;

    private static WireMockServer start() {
        WireMockServer server = new WireMockServer(options().dynamicPort());
        server.start();

        return server;
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("panel.chatclient.enabled", () -> "true");
        registry.add("panel.chatclient.chat-base-url", () -> "http://localhost:" + CHAT.port());
    }

    @AfterAll
    static void stop() {
        CHAT.stop();
    }

    @BeforeEach
    void setUp() {
        CHAT.resetAll();
        org.mockito.Mockito.reset(MOCK_TOKENS);
        member = linked(newMember("Ola", "Czat", "mazowieckie"));
        when(MOCK_TOKENS.access(anyLong(), anySet())).thenReturn(Optional.empty());
    }

    private void connect() {
        when(MOCK_TOKENS.access(anyLong(), anySet())).thenReturn(Optional.of(new GoogleAccess("tok", "ola@mlodzirazem.org")));
    }

    private static void json(com.github.tomakehurst.wiremock.client.MappingBuilder mapping, String body) {
        CHAT.stubFor(mapping.willReturn(aResponse().withHeader("Content-Type", "application/json").withBody(body)));
    }

    @Test
    void withoutAGrantEveryEndpointAsksForConsent() {
        assertThat(get(member, "/chat/spaces").status()).isEqualTo(409);
        assertThat(get(member, "/chat/spaces").code()).isEqualTo("GOOGLE_GRANT_REQUIRED");
        assertThat(get(member, "/chat/spaces/spaces~AAA/messages").status()).isEqualTo(409);
        assertThat(post(member, "/chat/spaces/spaces~AAA/read", Map.of()).status()).isEqualTo(409);
        assertThat(post(member, "/chat/direct", Map.of("email", "jan@mlodzirazem.org")).status()).isEqualTo(409);
    }

    @Test
    void peopleComeFromTheMemberRegistryWithoutAGrant() {
        var zofia = newMember("Zofia", "Rozmowna", "mazowieckie");
        jdbc.update("UPDATE members SET status = 'ACTIVE' WHERE id = ?", zofia.getId());

        Res res = get(member, "/chat/people?q=ROZMOWN");

        assertThat(res.status()).isEqualTo(200);
        assertThat(res.body().size()).isEqualTo(1);
        assertThat(res.body().path(0).path("email").asString()).isEqualTo(zofia.getDomainEmail());
        assertThat(res.body().path(0).path("name").asString()).contains("Zofia");
        assertThat(res.body().path(0).size()).isEqualTo(2);
    }

    @Test
    void peopleIgnoreShortQueriesAndOrganAddresses() {
        var board = board("mazowieckie");
        jdbc.update("UPDATE bodies SET email = 'zo-czat@example.org' WHERE id = ?", board.getId());

        assertThat(get(member, "/chat/people?q=r").body().size()).isZero();
        assertThat(get(member, "/chat/people").body().size()).isZero();
        assertThat(get(member, "/chat/people?q=zo-czat").body().size()).isZero();
    }

    @Test
    void messagesAreReturnedNewestFirst() {
        connect();
        json(WireMock.get(urlPathEqualTo("/v1/spaces/AAA/messages")), """
            {"messages":[{"name":"spaces/AAA/messages/m2.m2","sender":{"name":"users/1","displayName":"Jan","type":"HUMAN"},
            "text":"Dwa","createTime":"2026-12-05T10:00:00Z","thread":{"name":"spaces/AAA/threads/t1"}}],"nextPageToken":"n1"}
            """);

        Res res = get(member, "/chat/spaces/spaces~AAA/messages");

        assertThat(res.status()).isEqualTo(200);
        assertThat(res.body().path("messages").get(0).path("text").asString()).isEqualTo("Dwa");
        assertThat(res.body().path("nextPageToken").asString()).isEqualTo("n1");
    }

    @Test
    void postEditDeleteAndReactionsAreForwarded() {
        connect();
        json(WireMock.post(urlPathEqualTo("/v1/spaces/AAA/messages")), "{\"name\":\"spaces/AAA/messages/m3.m3\",\"text\":\"Cześć\"}");
        json(WireMock.patch(urlPathEqualTo("/v1/spaces/AAA/messages/m3.m3")), "{\"name\":\"spaces/AAA/messages/m3.m3\",\"text\":\"Hej\"}");
        json(WireMock.delete(urlPathEqualTo("/v1/spaces/AAA/messages/m3.m3")), "{}");
        json(WireMock.post(urlPathEqualTo("/v1/spaces/AAA/messages/m3.m3/reactions")), "{\"name\":\"spaces/AAA/messages/m3.m3/reactions/r1\"}");

        assertThat(post(member, "/chat/spaces/spaces~AAA/messages", Map.of("text", "Cześć")).status()).isEqualTo(200);
        assertThat(patch(member, "/chat/messages/spaces~AAA~messages~m3.m3", Map.of("text", "Hej")).body().path("text").asString())
            .isEqualTo("Hej");
        assertThat(post(member, "/chat/messages/spaces~AAA~messages~m3.m3/reactions", Map.of("emoji", "👍")).status()).isEqualTo(204);
        assertThat(delete(member, "/chat/messages/spaces~AAA~messages~m3.m3").status()).isEqualTo(204);
    }

    @Test
    void invalidIdentifiersAreRejectedBeforeCallingGoogle() {
        connect();

        assertThat(get(member, "/chat/spaces/spaces~A!B/messages").status()).isEqualTo(400);
        assertThat(delete(member, "/chat/messages/spaces~AAA~threads~x").status()).isEqualTo(400);
        assertThat(CHAT.getAllServeEvents()).isEmpty();
    }

    @Test
    void aThrottledReadIsRetriedAndAPersistentOneIsReported() {
        connect();
        CHAT.stubFor(WireMock.get(urlPathEqualTo("/v1/spaces")).inScenario("throttle")
            .whenScenarioStateIs(Scenario.STARTED).willReturn(aResponse().withStatus(429)).willSetStateTo("open"));
        CHAT.stubFor(WireMock.get(urlPathEqualTo("/v1/spaces")).inScenario("throttle")
            .whenScenarioStateIs("open").willReturn(aResponse()
                .withHeader("Content-Type", "application/json").withBody("{}")));

        assertThat(get(member, "/chat/spaces").status()).isEqualTo(200);

        CHAT.resetAll();
        CHAT.stubFor(WireMock.get(urlPathEqualTo("/v1/spaces/AAA/messages")).willReturn(aResponse().withStatus(429)));

        Res res = get(member, "/chat/spaces/spaces~AAA/messages");

        assertThat(res.status()).isEqualTo(503);
        assertThat(res.code()).isEqualTo("CHAT_THROTTLED");
    }

    @Test
    void teamsGroupBoundSpacesUnderTheirOrgan() {
        Long body = jdbc.queryForObject("INSERT INTO bodies (name) VALUES ('ZO Mazowieckie') RETURNING id", Long.class);
        jdbc.update("INSERT INTO chat_channel_bindings (owner_kind, owner_ref, provider, space_name, display_name_cached) "
            + "VALUES ('BODY', ?, 'GOOGLE_CHAT', 'spaces/AAA', 'rekrutacja')", Long.toString(body));
        jdbc.update("INSERT INTO body_linked_resources (body_id, kind, address) VALUES (?, 'DRIVE_FOLDER', 'https://drive.google.com/x')", body);

        Res res = post(member, "/chat/teams", Map.of("spaces", List.of("spaces/AAA")));

        assertThat(res.status()).isEqualTo(200);
        String json = res.body().toString();

        assertThat(json).contains("ZO Mazowieckie", "\"shortName\":\"ZM\"", "https://drive.google.com/x", "spaces/AAA");

        String other = post(member, "/chat/teams", Map.of("spaces", List.of("spaces/ZZZ"))).body().toString();

        assertThat(other).doesNotContain("ZO Mazowieckie", "https://drive.google.com/x");
    }
}
