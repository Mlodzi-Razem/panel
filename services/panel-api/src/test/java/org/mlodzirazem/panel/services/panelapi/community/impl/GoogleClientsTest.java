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

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.community.CalendarEvent;
import org.mlodzirazem.panel.services.panelapi.community.ChatThread;
import org.mlodzirazem.panel.services.panelapi.community.CommunityBackendException;
import org.mlodzirazem.panel.services.panelapi.community.CommunityProperties;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** The Google adapters against a mocked HTTP layer: no real call, no real key. */
class GoogleClientsTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-29T10:00:00Z"), ZoneOffset.UTC);
    private static final String SPACE = "spaces/AAAATEST";
    private static final String TOKEN_URI = "https://token.example/token";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final RestClient rest = builder.build();
    private final KeyPair keys = generateKeys();
    private final GoogleAccessTokens tokens = new GoogleAccessTokens("panel@test.iam.example", keys.getPrivate(), TOKEN_URI,
        null, rest, CLOCK);
    private final CommunityProperties properties = new CommunityProperties("google", "disabled", null, null, null, null,
        null, null, false, 0);

    private static KeyPair generateKeys() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private void expectToken() {
        server.expect(requestTo(TOKEN_URI))
              .andExpect(method(HttpMethod.POST))
              .andExpect(content().string(org.hamcrest.Matchers.containsString("grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer")))
              .andRespond(withSuccess("{\"access_token\":\"tok\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
    }

    @Test
    void theAssertionIsASignedJwtForTheRequestedScopeWithoutASubjectByDefault() throws Exception {
        String jwt = tokens.assertion("scope-a scope-b");
        String[] parts = jwt.split("\\.");

        assertThat(parts).hasSize(3);

        var claims = JsonMapper.builder().build().readTree(Base64.getUrlDecoder().decode(parts[1]));
        assertThat(claims.path("iss").asString()).isEqualTo("panel@test.iam.example");
        assertThat(claims.path("scope").asString()).isEqualTo("scope-a scope-b");
        assertThat(claims.path("aud").asString()).isEqualTo(TOKEN_URI);
        assertThat(claims.has("sub")).isFalse();
        assertThat(claims.path("exp").asLong() - claims.path("iat").asLong()).isEqualTo(3600);

        Signature verify = Signature.getInstance("SHA256withRSA");
        verify.initVerify(keys.getPublic());
        verify.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(verify.verify(Base64.getUrlDecoder().decode(parts[2]))).isTrue();
    }

    @Test
    void aDelegatedUserIsTheSubject() throws Exception {
        GoogleAccessTokens delegated = new GoogleAccessTokens("panel@test.iam.example", keys.getPrivate(), TOKEN_URI,
            "panel-bot@mlodzirazem.org", rest, CLOCK);
        String payload = delegated.assertion("s").split("\\.")[1];

        assertThat(JsonMapper.builder().build().readTree(Base64.getUrlDecoder().decode(payload)).path("sub").asString())
            .isEqualTo("panel-bot@mlodzirazem.org");
        assertThat(delegated.delegated()).isTrue();
    }

    @Test
    void tokensAreCachedPerScope() {
        expectToken();

        assertThat(tokens.bearer("s")).isEqualTo("tok");
        assertThat(tokens.bearer("s")).isEqualTo("tok");
        server.verify();
    }

    @Test
    void listsMessagesAndGroupsThemIntoThreadsWithRepliesAndReactions() {
        expectToken();
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://chat.googleapis.com/v1/spaces/AAAATEST/messages?")))
              .andExpect(method(HttpMethod.GET))
              .andExpect(header("Authorization", "Bearer tok"))
              .andExpect(queryParam("orderBy", org.hamcrest.Matchers.containsString("createTime")))
              .andRespond(withSuccess("""
                  {"messages": [
                    {"name":"spaces/AAAATEST/messages/m3","createTime":"2026-11-28T12:00:00Z","threadReply":true,
                     "text":"Odpowiedź\\n\\n— Jan N.","thread":{"name":"spaces/AAAATEST/threads/t1"},
                     "sender":{"type":"HUMAN","displayName":"Jan Nowak"},
                     "emojiReactionSummaries":[{"reactionCount":2}]},
                    {"name":"spaces/AAAATEST/messages/m1","createTime":"2026-11-27T09:00:00Z",
                     "text":"[Pytanie] #kampanie\\n\\nCo dalej?\\n\\n— Ada K.","thread":{"name":"spaces/AAAATEST/threads/t1"},
                     "sender":{"type":"BOT","displayName":"Panel"},
                     "emojiReactionSummaries":[{"reactionCount":3},{"reactionCount":1}]},
                    {"name":"spaces/AAAATEST/messages/m2","createTime":"2026-11-28T08:00:00Z",
                     "text":"Zwykła wiadomość","thread":{"name":"spaces/AAAATEST/threads/t2"},
                     "sender":{"type":"HUMAN","displayName":"Ewa Test"}},
                    {"name":"spaces/AAAATEST/messages/old","createTime":"2026-11-20T08:00:00Z","threadReply":true,
                     "text":"sierota","thread":{"name":"spaces/AAAATEST/threads/gone"}}
                  ]}
                  """, MediaType.APPLICATION_JSON));

        List<ChatThread> threads = new GoogleChatSpaceClient(properties, tokens, rest, CLOCK).listThreads(SPACE, 10);

        assertThat(threads).extracting(ChatThread::id).containsExactly("spaces/AAAATEST/threads/t1", "spaces/AAAATEST/threads/t2");
        ChatThread first = threads.getFirst();
        assertThat(first.senderName()).isNull();
        assertThat(first.replyCount()).isEqualTo(1);
        assertThat(first.reactionCount()).isEqualTo(6);
        assertThat(first.lastActivityAt()).isEqualTo(Instant.parse("2026-11-28T12:00:00Z"));
        assertThat(first.replies().getFirst().id()).isEqualTo("spaces/AAAATEST/messages/m3");
        assertThat(first.replies().getFirst().senderName()).isEqualTo("Jan Nowak");
        assertThat(threads.get(1).senderName()).isEqualTo("Ewa Test");
        server.verify();
    }

    @Test
    void createsAThreadWithTheFallbackReplyOption() {
        expectToken();
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://chat.googleapis.com/v1/spaces/AAAATEST/messages?")))
              .andExpect(method(HttpMethod.POST))
              .andExpect(queryParam("messageReplyOption", org.hamcrest.Matchers.is("REPLY_MESSAGE_FALLBACK_TO_NEW_THREAD")))
              .andExpect(header("Authorization", "Bearer tok"))
              .andExpect(jsonPath("$.text").value("[Dyskusja]\n\ntreść\n\n— Ada K."))
              .andExpect(jsonPath("$.thread.threadKey").exists())
              .andRespond(withSuccess("""
                  {"name":"spaces/AAAATEST/messages/n1","createTime":"2026-11-29T10:00:01Z","text":"[Dyskusja]\\n\\ntreść\\n\\n— Ada K.",
                   "thread":{"name":"spaces/AAAATEST/threads/new"},"sender":{"type":"BOT","displayName":"Panel"}}
                  """, MediaType.APPLICATION_JSON));

        ChatThread created = new GoogleChatSpaceClient(properties, tokens, rest, CLOCK)
            .createThread(SPACE, "[Dyskusja]\n\ntreść\n\n— Ada K.");

        assertThat(created.id()).isEqualTo("spaces/AAAATEST/threads/new");
        server.verify();
    }

    @Test
    void httpErrorsBecomeShortCodesWithoutBodies() {
        expectToken();
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://chat.googleapis.com/")))
              .andRespond(withStatus(HttpStatus.FORBIDDEN).body("secret details").contentType(MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> new GoogleChatSpaceClient(properties, tokens, rest, CLOCK).listThreads(SPACE, 5))
            .isInstanceOfSatisfying(CommunityBackendException.class, e -> assertThat(e.code()).isEqualTo("CHAT_HTTP_403"));
    }

    @Test
    void threadLinksFollowTheTemplateOrFallBackToTheSpace() {
        assertThat(properties.threadUrl(SPACE, "spaces/AAAATEST/threads/t9"))
            .isEqualTo("https://mail.google.com/chat/u/0/#chat/space/AAAATEST");
        assertThat(new CommunityProperties("google", null, null, "https://chat.example/{space}/{thread}",
            null, null, null, null, false, 0).threadUrl(SPACE, "spaces/AAAATEST/threads/t9")).isEqualTo("https://chat.example/AAAATEST/t9");
    }

    @Test
    void aDeletedOrForbiddenSpaceIsGoneButAnOutageIsNot() {
        expectToken();
        HttpStatus[] gone = {HttpStatus.NOT_FOUND, HttpStatus.FORBIDDEN, HttpStatus.GONE};

        for (HttpStatus status : gone) {
            server.expect(requestTo("https://chat.googleapis.com/v1/spaces/AAAATEST")).andRespond(withStatus(status));
        }
        server.expect(requestTo("https://chat.googleapis.com/v1/spaces/AAAATEST")).andRespond(withStatus(HttpStatus.BAD_GATEWAY));

        GoogleChatSpaceClient client = new GoogleChatSpaceClient(properties, tokens, rest, CLOCK);

        for (int i = 0; i < gone.length; i++) {
            assertThatThrownBy(() -> client.space(SPACE))
                .isInstanceOfSatisfying(CommunityBackendException.class, e -> assertThat(e.isGone()).isTrue());
        }

        assertThatThrownBy(() -> client.space(SPACE))
            .isInstanceOfSatisfying(CommunityBackendException.class, e -> {
                assertThat(e.isGone()).isFalse();
                assertThat(e.code()).isEqualTo("CHAT_HTTP_502");
            });
    }

    @Test
    void spaceGetReturnsTheNameAndTheDisplayName() {
        expectToken();
        server.expect(requestTo("https://chat.googleapis.com/v1/spaces/AAAATEST"))
              .andRespond(withSuccess("{\"name\":\"spaces/AAAATEST\",\"displayName\":\"Kawiarnia\"}", MediaType.APPLICATION_JSON));

        var info = new GoogleChatSpaceClient(properties, tokens, rest, CLOCK).space(SPACE);

        assertThat(info.name()).isEqualTo(SPACE);
        assertThat(info.displayName()).isEqualTo("Kawiarnia");
    }

    @Test
    void historyPagesCarryTheTokenAndStopWithoutOne() {
        expectToken();
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://chat.googleapis.com/v1/spaces/AAAATEST/messages?")))
              .andExpect(queryParam("pageToken", org.hamcrest.Matchers.is("tok1")))
              .andExpect(queryParam("orderBy", org.hamcrest.Matchers.containsString("asc")))
              .andRespond(withSuccess("""
                  {"messages":[{"name":"spaces/AAAATEST/messages/a","createTime":"2026-01-01T10:00:00Z","text":"x",
                   "thread":{"name":"spaces/AAAATEST/threads/z"}}]}
                  """, MediaType.APPLICATION_JSON));

        var page = new GoogleChatSpaceClient(properties, tokens, rest, CLOCK).listAllMessages(SPACE, "tok1");

        assertThat(page.messages()).hasSize(1);
        assertThat(page.nextPageToken()).isNull();
    }

    @Test
    void listsCalendarEventsTimedAndAllDayAndSkipsCancelled() {
        expectToken();
        server.expect(requestTo(org.hamcrest.Matchers.startsWith("https://www.googleapis.com/calendar/v3/calendars/cal")))
              .andExpect(queryParam("singleEvents", org.hamcrest.Matchers.is("true")))
              .andExpect(queryParam("orderBy", org.hamcrest.Matchers.is("startTime")))
              .andRespond(withSuccess("""
                  {"items":[
                    {"id":"e1","summary":"Spotkanie","start":{"dateTime":"2026-12-01T18:00:00+01:00"},
                     "end":{"dateTime":"2026-12-01T19:00:00+01:00"},"location":"Online","htmlLink":"https://calendar.example/e1"},
                    {"id":"e2","summary":"Zjazd","start":{"date":"2026-12-12"},"end":{"date":"2026-12-14"}},
                    {"id":"e3","status":"cancelled","summary":"Odwołane","start":{"date":"2026-12-20"}}
                  ]}
                  """, MediaType.APPLICATION_JSON));

        List<CalendarEvent> events = new GoogleCalendarClient("cal@group.example", tokens, rest)
            .upcoming(CLOCK.instant(), 5);

        assertThat(events).extracting(CalendarEvent::id).containsExactly("e1", "e2");
        assertThat(events.getFirst().start()).isEqualTo(Instant.parse("2026-12-01T17:00:00Z"));
        assertThat(events.getFirst().allDay()).isFalse();
        assertThat(events.get(1).allDay()).isTrue();
        assertThat(events.get(1).endDate()).hasToString("2026-12-14");
        server.verify();
    }
}
