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

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.MappingBuilder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientException;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.AttachmentContent;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.MessagePage;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.MessageView;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.PostRequest;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.ReactionDetail;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.SpacePage;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.SpaceType;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.UploadFile;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleAccess;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleUserTokens;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.List;
import java.util.Optional;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.patch;
import static com.github.tomakehurst.wiremock.client.WireMock.patchRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;

class DefaultChatClientServiceTest {
    private static final WireMockServer CHAT = new WireMockServer(options().dynamicPort());

    private final GoogleUserTokens tokens = Mockito.mock(GoogleUserTokens.class);
    private final AuditLog audit = Mockito.mock(AuditLog.class);
    private DefaultChatClientService service;

    @BeforeAll
    static void start() {
        CHAT.start();
    }

    @AfterAll
    static void stop() {
        CHAT.stop();
    }

    @BeforeEach
    void setUp() {
        CHAT.resetAll();
        Mockito.when(tokens.access(eq(7L), anySet())).thenReturn(Optional.of(new GoogleAccess("tok", "me@mlodzirazem.org")));
        Mockito.when(tokens.access(eq(8L), anySet())).thenReturn(Optional.empty());
        service = new DefaultChatClientService(tokens, new ChatApiClient("http://localhost:" + CHAT.port()), audit, 30);
    }

    private static void json(MappingBuilder mapping, String body) {
        CHAT.stubFor(mapping.willReturn(aResponse().withHeader("Content-Type", "application/json").withBody(body)));
    }

    @Test
    void spacesCarryUnreadStateAndDirectNamesFromMembers() {
        json(get(urlPathEqualTo("/v1/spaces")), """
            {"spaces":[
            {"name":"spaces/AAA","spaceType":"SPACE","displayName":"Zarząd","lastActiveTime":"2026-12-05T10:00:00Z"},
            {"name":"spaces/BBB","spaceType":"DIRECT_MESSAGE","lastActiveTime":"2026-12-05T11:00:00Z"}],
            "nextPageToken":"next"}
            """);
        json(get(urlPathEqualTo("/v1/users/me/spaces/AAA/spaceReadState")), "{\"lastReadTime\":\"2026-12-05T09:00:00Z\"}");
        json(get(urlPathEqualTo("/v1/users/me/spaces/BBB/spaceReadState")), "{\"lastReadTime\":\"2026-12-05T12:00:00Z\"}");
        json(get(urlPathEqualTo("/v1/spaces/BBB/members")), """
            {"memberships":[{"member":{"name":"users/1","displayName":"Ja","email":"me@mlodzirazem.org"}},
            {"member":{"name":"users/2","displayName":"Jan Kowalski","email":"jan@mlodzirazem.org"}}]}
            """);

        SpacePage page = service.spaces(7, null);

        assertThat(page.nextPageToken()).isEqualTo("next");
        assertThat(page.spaces()).extracting("name").containsExactly("spaces/BBB", "spaces/AAA");
        assertThat(page.spaces().get(0).displayName()).isEqualTo("Jan Kowalski");
        assertThat(page.spaces().get(0).type()).isEqualTo(SpaceType.DIRECT_MESSAGE);
        assertThat(page.spaces().get(0).unread()).isFalse();
        assertThat(page.spaces().get(1).unread()).isTrue();
        CHAT.verify(getRequestedFor(urlPathEqualTo("/v1/spaces")).withHeader("Authorization", equalTo("Bearer tok")));
    }

    @Test
    void messagesAreParsedWithThreadsReactionsAttachmentsAndOwnership() {
        json(get(urlPathEqualTo("/v1/spaces/AAA/messages")), """
            {"messages":[
            {"name":"spaces/AAA/messages/m1.m1","sender":{"name":"users/1","displayName":"Ja","type":"HUMAN","email":"me@mlodzirazem.org"},
            "text":"Cześć","formattedText":"*Cześć*","createTime":"2026-12-05T10:00:00Z","thread":{"name":"spaces/AAA/threads/t1"},
            "threadReply":true,
            "quotedMessageMetadata":{"name":"spaces/AAA/messages/m0.m0","quotedMessageSnapshot":{"sender":"Jan","text":"Pierwsza"}},
            "attachment":[{"name":"spaces/AAA/messages/m1.m1/attachments/a1","contentName":"plan.pdf","contentType":"application/pdf"}],
            "emojiReactionSummaries":[{"emoji":{"unicode":"👍"},"reactionCount":2}]},
            {"name":"spaces/AAA/messages/m2.m2","sender":{"name":"users/2","displayName":"Jan","type":"HUMAN","email":"jan@mlodzirazem.org"},"text":"Hej"}]}
            """);

        MessagePage page = service.messages(7, "spaces~AAA", null, "spaces~AAA~threads~t1");

        CHAT.verify(getRequestedFor(urlPathEqualTo("/v1/spaces/AAA/messages"))
            .withQueryParam("orderBy", equalTo("createTime DESC"))
            .withQueryParam("filter", equalTo("thread.name = spaces/AAA/threads/t1")));
        MessageView first = page.messages().get(0);
        assertThat(first.mine()).isTrue();
        assertThat(first.threadReply()).isTrue();
        assertThat(first.formattedText()).isEqualTo("*Cześć*");
        assertThat(first.quotedMessage().text()).isEqualTo("Pierwsza");
        assertThat(first.attachments().get(0).contentName()).isEqualTo("plan.pdf");
        assertThat(first.reactions().get(0).count()).isEqualTo(2);
        assertThat(page.messages().get(1).mine()).isFalse();
        assertThat(page.messages().get(1).formattedText()).isEqualTo("Hej");
    }

    @Test
    void postRepliesInTheThreadAndAuditsWithoutContent() {
        json(post(urlPathEqualTo("/v1/spaces/AAA/messages")), "{\"name\":\"spaces/AAA/messages/m9.m9\",\"text\":\"Tajne\"}");

        MessageView sent = service.post(7, "spaces~AAA", new PostRequest("Tajne", "spaces/AAA/threads/t1"));

        assertThat(sent.mine()).isTrue();
        CHAT.verify(postRequestedFor(urlPathEqualTo("/v1/spaces/AAA/messages"))
            .withQueryParam("messageReplyOption", equalTo("REPLY_MESSAGE_FALLBACK_TO_NEW_THREAD"))
            .withRequestBody(equalToJson("{\"text\":\"Tajne\",\"thread\":{\"name\":\"spaces/AAA/threads/t1\"}}")));
        ArgumentCaptor<AuditPayload> payload = ArgumentCaptor.forClass(AuditPayload.class);
        Mockito.verify(audit).record(eq("CHAT_MESSAGE_SENT"), payload.capture());
        assertThat(payload.getValue().ids()).containsEntry("memberId", 7L);
        assertThat(payload.getValue().toString()).doesNotContain("Tajne");
    }

    @Test
    void filesAreUploadedFirstAndAttachedByTheirDataRefs() {
        json(post(urlPathEqualTo("/upload/v1/spaces/AAA/attachments:upload")),
            "{\"attachmentDataRef\":{\"resourceName\":\"res1\",\"attachmentUploadToken\":\"tok1\"}}");
        json(post(urlPathEqualTo("/v1/spaces/AAA/messages")), "{\"name\":\"spaces/AAA/messages/m9.m9\"}");

        MessageView sent = service.post(7, "spaces~AAA", new PostRequest("", null),
            List.of(new UploadFile("../plan.pdf", "application/pdf; charset=x", new byte[]{1, 2, 3})));

        assertThat(sent.name()).isEqualTo("spaces/AAA/messages/m9.m9");
        CHAT.verify(postRequestedFor(urlPathEqualTo("/upload/v1/spaces/AAA/attachments:upload"))
            .withQueryParam("uploadType", equalTo("multipart"))
            .withHeader("Content-Type", com.github.tomakehurst.wiremock.client.WireMock.containing("multipart/related"))
            .withRequestBody(com.github.tomakehurst.wiremock.client.WireMock.containing("\"filename\":\"plan.pdf\""))
            .withRequestBody(com.github.tomakehurst.wiremock.client.WireMock.containing("Content-Type: application/pdf\r\n")));
        CHAT.verify(postRequestedFor(urlPathEqualTo("/v1/spaces/AAA/messages")).withRequestBody(equalToJson(
            "{\"attachment\":[{\"attachmentDataRef\":{\"resourceName\":\"res1\",\"attachmentUploadToken\":\"tok1\"}}]}")));
    }

    @Test
    void tooManyOrTooLargeOrEmptyFilesAreRejectedBeforeCallingGoogle() {
        List<UploadFile> many = java.util.Collections.nCopies(11, new UploadFile("a.txt", "text/plain", new byte[]{1}));
        UploadFile big = new UploadFile("b.bin", "application/octet-stream", new byte[26 * 1024 * 1024]);

        assertThatThrownBy(() -> service.post(7, "spaces~AAA", new PostRequest("x", null), many))
            .isInstanceOfSatisfying(ChatClientException.class, e -> assertThat(e.getCode()).isEqualTo("CHAT_ATTACHMENT_TOO_LARGE"));
        assertThatThrownBy(() -> service.post(7, "spaces~AAA", new PostRequest("x", null), List.of(big)))
            .isInstanceOfSatisfying(ChatClientException.class, e -> assertThat(e.getCode()).isEqualTo("CHAT_ATTACHMENT_TOO_LARGE"));
        assertThatThrownBy(() -> service.post(7, "spaces~AAA", new PostRequest("x", null),
            List.of(new UploadFile("c.txt", "text/plain", new byte[0]))))
            .isInstanceOfSatisfying(ChatClientException.class, e -> assertThat(e.getCode()).isEqualTo("CHAT_ATTACHMENT_EMPTY"));
        assertThat(CHAT.getAllServeEvents()).isEmpty();
    }

    @Test
    void replyQuotesTheOriginalWithItsLastUpdateTime() {
        json(get(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1")),
            "{\"name\":\"spaces/AAA/messages/m1.m1\",\"createTime\":\"2026-12-05T10:00:00Z\",\"lastUpdateTime\":\"2026-12-05T10:05:00Z\"}");
        json(post(urlPathEqualTo("/v1/spaces/AAA/messages")), "{\"name\":\"spaces/AAA/messages/m9.m9\"}");

        service.post(7, "spaces~AAA", new PostRequest("Odp", null, "spaces/AAA/messages/m1.m1"));

        CHAT.verify(postRequestedFor(urlPathEqualTo("/v1/spaces/AAA/messages")).withRequestBody(equalToJson(
            "{\"text\":\"Odp\",\"quotedMessageMetadata\":{\"name\":\"spaces/AAA/messages/m1.m1\",\"lastUpdateTime\":\"2026-12-05T10:05:00Z\"}}")));
    }

    @Test
    void aRejectedQuoteFallsBackToAPlainMessage() {
        json(get(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1")),
            "{\"name\":\"spaces/AAA/messages/m1.m1\",\"createTime\":\"2026-12-05T10:00:00Z\"}");
        json(post(urlPathEqualTo("/v1/spaces/AAA/messages")), "{\"name\":\"spaces/AAA/messages/m9.m9\"}");
        CHAT.stubFor(post(urlPathEqualTo("/v1/spaces/AAA/messages"))
            .withRequestBody(com.github.tomakehurst.wiremock.client.WireMock.containing("quotedMessageMetadata"))
            .willReturn(aResponse().withStatus(400)));

        MessageView sent = service.post(7, "spaces~AAA", new PostRequest("Odp", null, "spaces/AAA/messages/m1.m1"));

        assertThat(sent.name()).isEqualTo("spaces/AAA/messages/m9.m9");
        CHAT.verify(postRequestedFor(urlPathEqualTo("/v1/spaces/AAA/messages"))
            .withRequestBody(equalToJson("{\"text\":\"Odp\"}")));
    }

    @Test
    void quoteFromAnotherSpaceIsRejected() {
        assertThatThrownBy(() -> service.post(7, "spaces~AAA", new PostRequest("x", null, "spaces/BBB/messages/m1.m1")))
            .isInstanceOf(ChatClientException.class);
        assertThat(CHAT.getAllServeEvents()).isEmpty();
    }

    @Test
    void threadFromAnotherSpaceAndEmptyTextAreRejected() {
        assertThatThrownBy(() -> service.post(7, "spaces~AAA", new PostRequest("x", "spaces/BBB/threads/t1")))
            .isInstanceOf(ChatClientException.class);
        assertThatThrownBy(() -> service.post(7, "spaces~AAA", new PostRequest("   ", null)))
            .isInstanceOfSatisfying(ChatClientException.class, e -> assertThat(e.getCode()).isEqualTo("EMPTY_TEXT"));
        assertThat(CHAT.getAllServeEvents()).isEmpty();
    }

    @Test
    void editUsesTheTextMaskAndDeleteCallsDelete() {
        json(patch(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1")), "{\"name\":\"spaces/AAA/messages/m1.m1\",\"text\":\"Nowe\"}");
        json(delete(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1")), "{}");

        assertThat(service.edit(7, "spaces~AAA~messages~m1.m1", "Nowe").text()).isEqualTo("Nowe");
        service.delete(7, "spaces~AAA~messages~m1.m1");

        CHAT.verify(patchRequestedFor(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1")).withQueryParam("updateMask", equalTo("text")));
        CHAT.verify(deleteRequestedFor(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1")));
    }

    @Test
    void ownReactionIsFoundByEmailAndDeleted() {
        json(get(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions")), """
            {"reactions":[
            {"name":"spaces/AAA/messages/m1.m1/reactions/r1","user":{"name":"users/2","email":"jan@mlodzirazem.org"}},
            {"name":"spaces/AAA/messages/m1.m1/reactions/r2","user":{"name":"users/1","email":"me@mlodzirazem.org"}}]}
            """);
        json(delete(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions/r2")), "{}");

        service.removeReaction(7, "spaces~AAA~messages~m1.m1", "👍");

        CHAT.verify(getRequestedFor(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions"))
            .withQueryParam("filter", equalTo("emoji.unicode = \"👍\"")));
        CHAT.verify(deleteRequestedFor(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions/r2")));
        CHAT.verify(0, deleteRequestedFor(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions/r1")));
    }

    @Test
    void reactingTwiceRemovesTheOwnReactionFoundByGoogleId() {
        Mockito.when(tokens.access(eq(9L), anySet()))
            .thenReturn(Optional.of(new GoogleAccess("tok", "me@mlodzirazem.org", "42")));
        CHAT.stubFor(post(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions"))
            .willReturn(aResponse().withStatus(409).withHeader("Content-Type", "application/json")
                .withBody("{\"error\":{\"status\":\"ALREADY_EXISTS\"}}")));
        json(get(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions")), """
            {"reactions":[{"name":"spaces/AAA/messages/m1.m1/reactions/r9","user":{"name":"users/42"}}]}
            """);
        json(delete(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions/r9")), "{}");

        service.addReaction(9, "spaces~AAA~messages~m1.m1", "👍");

        CHAT.verify(getRequestedFor(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions"))
            .withQueryParam("filter", equalTo("emoji.unicode = \"👍\" AND user.name = \"users/42\"")));
        CHAT.verify(deleteRequestedFor(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions/r9")));
    }

    @Test
    void messagesMarkOwnReactionsAndLookThemUpOncePerCountSignature() {
        Mockito.when(tokens.access(eq(9L), anySet()))
            .thenReturn(Optional.of(new GoogleAccess("tok", "me@mlodzirazem.org", "42")));
        json(get(urlPathEqualTo("/v1/spaces/AAA/messages")), """
            {"messages":[
            {"name":"spaces/AAA/messages/m1.m1","sender":{"name":"users/1","type":"HUMAN"},"text":"a",
            "emojiReactionSummaries":[{"emoji":{"unicode":"👍"},"reactionCount":2},{"emoji":{"unicode":"🎉"},"reactionCount":1}]},
            {"name":"spaces/AAA/messages/m2.m2","sender":{"name":"users/1","type":"HUMAN"},"text":"b"}]}
            """);
        json(get(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions")), """
            {"reactions":[
            {"name":"spaces/AAA/messages/m1.m1/reactions/r1","user":{"name":"users/42"},"emoji":{"unicode":"👍"}},
            {"name":"spaces/AAA/messages/m1.m1/reactions/r2","user":{"name":"users/2"},"emoji":{"unicode":"👍"}},
            {"name":"spaces/AAA/messages/m1.m1/reactions/r3","user":{"name":"users/2"},"emoji":{"unicode":"🎉"}}]}
            """);

        MessagePage first = service.messages(9, "spaces~AAA", null, null);
        MessagePage second = service.messages(9, "spaces~AAA", null, null);

        assertThat(first.messages().get(0).reactions()).extracting("emoji", "count", "mine")
            .containsExactly(tuple("👍", 2, true), tuple("🎉", 1, false));
        assertThat(second.messages().get(0).reactions().get(0).mine()).isTrue();
        assertThat(first.messages().get(1).reactions()).isEmpty();
        CHAT.verify(1, getRequestedFor(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions"))
            .withQueryParam("pageSize", equalTo("200")));
    }

    @Test
    void aFailingReactionLookupKeepsTheMessagesWithoutOwnership() {
        json(get(urlPathEqualTo("/v1/spaces/AAA/messages")), """
            {"messages":[{"name":"spaces/AAA/messages/m1.m1","sender":{"name":"users/1","type":"HUMAN"},"text":"a",
            "emojiReactionSummaries":[{"emoji":{"unicode":"👍"},"reactionCount":1}]}]}
            """);
        CHAT.stubFor(get(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions"))
            .willReturn(aResponse().withStatus(500)));

        MessagePage page = service.messages(7, "spaces~AAA", null, null);

        assertThat(page.messages().get(0).reactions()).extracting("count", "mine").containsExactly(tuple(1, false));
    }

    @Test
    void reactionDetailsGroupUsersPerEmojiAndFlagOwn() {
        json(get(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions")), """
            {"reactions":[
            {"name":"spaces/AAA/messages/m1.m1/reactions/r1","user":{"name":"users/2","displayName":"Jan"},"emoji":{"unicode":"👍"}},
            {"name":"spaces/AAA/messages/m1.m1/reactions/r2","user":{"name":"users/1","email":"me@mlodzirazem.org"},"emoji":{"unicode":"👍"}},
            {"name":"spaces/AAA/messages/m1.m1/reactions/r3","user":{"name":"users/2"},"emoji":{"unicode":"🎉"}}]}
            """);

        List<ReactionDetail> details = service.reactions(7, "spaces~AAA~messages~m1.m1");

        assertThat(details).extracting("emoji", "count", "mine")
            .containsExactly(tuple("👍", 2, true), tuple("🎉", 1, false));
        assertThat(details.get(0).users()).extracting("name", "displayName", "mine")
            .containsExactly(tuple("users/2", "Jan", false), tuple("users/1", "", true));
    }

    @Test
    void addingAReactionPostsTheUnicodeEmoji() {
        json(post(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions")),
            "{\"name\":\"spaces/AAA/messages/m1.m1/reactions/r1\"}");

        service.addReaction(7, "spaces~AAA~messages~m1.m1", "❤️");

        CHAT.verify(postRequestedFor(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1/reactions"))
            .withRequestBody(equalToJson("{\"emoji\":{\"unicode\":\"❤️\"}}")));
    }

    @Test
    void unreadStateIsCachedUntilTheSpaceBecomesActiveOrIsMarkedRead() {
        json(get(urlPathEqualTo("/v1/spaces")), """
            {"spaces":[{"name":"spaces/AAA","displayName":"Zarząd","spaceType":"SPACE","lastActiveTime":"2026-12-05T10:00:00Z"}]}
            """);
        json(get(urlPathEqualTo("/v1/users/me/spaces/AAA/spaceReadState")), "{\"lastReadTime\":\"2026-12-05T09:00:00Z\"}");
        json(patch(urlPathEqualTo("/v1/users/me/spaces/AAA/spaceReadState")), "{}");

        service.spaces(7, null);
        service.spaces(7, null);

        CHAT.verify(1, getRequestedFor(urlPathEqualTo("/v1/users/me/spaces/AAA/spaceReadState")));

        service.markRead(7, "spaces/AAA");
        service.spaces(7, null);

        CHAT.verify(2, getRequestedFor(urlPathEqualTo("/v1/users/me/spaces/AAA/spaceReadState")));
    }

    @Test
    void aFailingReadStateDoesNotHideTheSpaceList() {
        json(get(urlPathEqualTo("/v1/spaces")), """
            {"spaces":[{"name":"spaces/CCC","displayName":"Zarząd","spaceType":"SPACE","lastActiveTime":"2026-12-05T10:00:00Z"}]}
            """);
        CHAT.stubFor(get(urlPathEqualTo("/v1/users/me/spaces/CCC/spaceReadState"))
            .willReturn(aResponse().withStatus(400).withHeader("Content-Type", "application/json")
                .withBody("{\"error\":{\"status\":\"FAILED_PRECONDITION\"}}")));

        SpacePage page = service.spaces(7, null);

        assertThat(page.spaces()).extracting(s -> s.name()).containsExactly("spaces/CCC");
        assertThat(page.spaces().getFirst().unread()).isFalse();
    }

    @Test
    void emojiWithQuotesIsRejected() {
        assertThatThrownBy(() -> service.addReaction(7, "spaces~AAA~messages~m1.m1", "\"x"))
            .isInstanceOfSatisfying(ChatClientException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_EMOJI"));
    }

    @Test
    void markReadPatchesTheReadState() {
        json(patch(urlPathEqualTo("/v1/users/me/spaces/AAA/spaceReadState")), "{}");

        service.markRead(7, "spaces~AAA");

        CHAT.verify(patchRequestedFor(urlPathEqualTo("/v1/users/me/spaces/AAA/spaceReadState"))
            .withQueryParam("updateMask", equalTo("lastReadTime")));
    }

    @Test
    void directFindsAnExistingConversation() {
        json(get(urlPathEqualTo("/v1/spaces:findDirectMessage")), "{\"name\":\"spaces/DDD\"}");

        assertThat(service.direct(7, "jan@mlodzirazem.org").space()).isEqualTo("spaces/DDD");
        CHAT.verify(0, postRequestedFor(urlPathEqualTo("/v1/spaces:setup")));
    }

    @Test
    void directCreatesTheConversationWhenNoneExists() {
        CHAT.stubFor(get(urlPathEqualTo("/v1/spaces:findDirectMessage")).willReturn(aResponse().withStatus(404)));
        json(post(urlPathEqualTo("/v1/spaces:setup")), "{\"name\":\"spaces/NEW\"}");

        assertThat(service.direct(7, "jan@mlodzirazem.org").space()).isEqualTo("spaces/NEW");
        CHAT.verify(postRequestedFor(urlPathEqualTo("/v1/spaces:setup")).withRequestBody(equalToJson(
            "{\"space\":{\"spaceType\":\"DIRECT_MESSAGE\"},\"memberships\":[{\"member\":{\"name\":\"users/jan@mlodzirazem.org\",\"type\":\"HUMAN\"}}]}")));
    }

    @Test
    void directRejectsMalformedAddresses() {
        assertThatThrownBy(() -> service.direct(7, "not an address"))
            .isInstanceOfSatisfying(ChatClientException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_EMAIL"));
    }

    @Test
    void attachmentIsDownloadedThroughTheMediaApi() {
        json(get(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1")), """
            {"name":"spaces/AAA/messages/m1.m1","attachment":[{"name":"spaces/AAA/messages/m1.m1/attachments/a1",
            "contentName":"plan.pdf","contentType":"application/pdf","source":"UPLOADED_CONTENT",
            "attachmentDataRef":{"resourceName":"RES123"}}]}
            """);
        CHAT.stubFor(get(urlPathEqualTo("/v1/media/RES123")).willReturn(aResponse()
            .withHeader("Content-Type", "application/pdf").withBody("PDF")));

        AttachmentContent content = service.attachment(7, "spaces~AAA~messages~m1.m1~attachments~a1");

        assertThat(content.filename()).isEqualTo("plan.pdf");
        assertThat(new String(content.data())).isEqualTo("PDF");
        CHAT.verify(getRequestedFor(urlPathEqualTo("/v1/media/RES123")).withQueryParam("alt", equalTo("media")));
    }

    @Test
    void driveAttachmentsAreNotDownloadable() {
        json(get(urlPathEqualTo("/v1/spaces/AAA/messages/m1.m1")), """
            {"attachment":[{"name":"spaces/AAA/messages/m1.m1/attachments/a1","source":"DRIVE_FILE","driveDataRef":{"driveFileId":"x"}}]}
            """);

        assertThatThrownBy(() -> service.attachment(7, "spaces~AAA~messages~m1.m1~attachments~a1"))
            .isInstanceOfSatisfying(ChatClientException.class, e -> assertThat(e.getCode()).isEqualTo("CHAT_ATTACHMENT_UNSUPPORTED"));
    }

    @Test
    void withoutAGrantNothingIsCalled() {
        assertThatThrownBy(() -> service.spaces(8, null))
            .isInstanceOfSatisfying(ChatClientException.class, e -> assertThat(e.getKind()).isEqualTo(ChatClientException.Kind.GRANT_REQUIRED));
        assertThat(CHAT.getAllServeEvents()).isEmpty();
    }

    @Test
    void scopeProblemsAreReportedAsAMissingGrantAndOtherForbiddenAsForbidden() {
        CHAT.stubFor(get(urlPathEqualTo("/v1/spaces/AAA/messages")).willReturn(aResponse().withStatus(403)
            .withBody("{\"error\":{\"status\":\"PERMISSION_DENIED\",\"details\":[{\"reason\":\"ACCESS_TOKEN_SCOPE_INSUFFICIENT\"}]}}")));
        CHAT.stubFor(get(urlPathEqualTo("/v1/spaces/BBB/messages")).willReturn(aResponse().withStatus(403)
            .withBody("{\"error\":{\"status\":\"PERMISSION_DENIED\"}}")));

        assertThatThrownBy(() -> service.messages(7, "spaces~AAA", null, null))
            .isInstanceOfSatisfying(ChatClientException.class, e -> assertThat(e.getKind()).isEqualTo(ChatClientException.Kind.GRANT_REQUIRED));
        assertThatThrownBy(() -> service.messages(7, "spaces~BBB", null, null))
            .isInstanceOfSatisfying(ChatClientException.class, e -> assertThat(e.getKind()).isEqualTo(ChatClientException.Kind.FORBIDDEN));
    }
}
