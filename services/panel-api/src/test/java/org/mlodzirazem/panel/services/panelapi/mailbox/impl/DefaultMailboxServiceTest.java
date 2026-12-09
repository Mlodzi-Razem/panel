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

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.verification.LoggedRequest;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleAccess;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleUserTokens;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxException;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.AttachmentContent;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ImageMode;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Label;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ModifyRequest;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.SendRequest;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.SendResult;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Sender;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ThreadDetail;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ThreadPage;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;

class DefaultMailboxServiceTest {
    private static final WireMockServer GMAIL = new WireMockServer(options().dynamicPort());
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String API = "/gmail/v1/users/me";

    private final GoogleUserTokens tokens = Mockito.mock(GoogleUserTokens.class);
    private final AuditLog audit = Mockito.mock(AuditLog.class);
    private DefaultMailboxService service;

    @BeforeAll
    static void start() {
        GMAIL.start();
    }

    @AfterAll
    static void stop() {
        GMAIL.stop();
    }

    @BeforeEach
    void setUp() {
        GMAIL.resetAll();
        Mockito.when(tokens.access(eq(7L), anySet())).thenReturn(Optional.of(new GoogleAccess("tok", "me@mlodzirazem.org")));
        Mockito.when(tokens.access(eq(8L), anySet())).thenReturn(Optional.empty());
        service = new DefaultMailboxService(tokens, new GmailClient("http://localhost:" + GMAIL.port()),
            new ImageProxy("k"), audit, 60);
    }

    private static String b64(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String header(String name, String value) {
        return "{\"name\":\"" + name + "\",\"value\":\"" + value + "\"}";
    }

    private static String threadJson() {
        return "{\"id\":\"t1\",\"messages\":[{\"id\":\"m1\",\"labelIds\":[\"INBOX\",\"UNREAD\"],\"internalDate\":\"1764547200000\","
            + "\"payload\":{\"mimeType\":\"multipart/mixed\",\"headers\":[" + header("From", "Jan Kowalski <jan@example.org>") + ","
            + header("To", "me@mlodzirazem.org") + "," + header("Subject", "=?UTF-8?B?WmHFvMOzxYLEhw==?=") + ","
            + header("Message-ID", "<m1@example.org>") + "],\"parts\":["
            + "{\"partId\":\"0\",\"mimeType\":\"multipart/alternative\",\"parts\":["
            + "{\"partId\":\"0.0\",\"mimeType\":\"text/plain\",\"headers\":[" + header("Content-Type", "text/plain; charset=UTF-8")
            + "],\"body\":{\"size\":5,\"data\":\"" + b64("Witaj") + "\"}},"
            + "{\"partId\":\"0.1\",\"mimeType\":\"text/html\",\"headers\":[" + header("Content-Type", "text/html; charset=UTF-8")
            + "],\"body\":{\"size\":90,\"data\":\"" + b64("<p onclick='x()'>Witaj</p><img src='cid:logo'>"
            + "<img src='https://t.example/p.gif'>") + "\"}}]},"
            + "{\"partId\":\"1\",\"mimeType\":\"image/png\",\"filename\":\"\",\"headers\":[" + header("Content-ID", "<logo>")
            + "],\"body\":{\"size\":3,\"attachmentId\":\"AT1\"}},"
            + "{\"partId\":\"2\",\"mimeType\":\"application/pdf\",\"filename\":\"umowa.pdf\",\"body\":{\"size\":9,\"attachmentId\":\"AT2\"}}"
            + "]}}]}";
    }

    @Test
    void threadIsParsedAndSanitised() {
        GMAIL.stubFor(get(urlPathEqualTo(API + "/threads/t1")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json").withBody(threadJson())));

        ThreadDetail hidden = service.thread(7, "t1", ImageMode.HIDE);

        assertThat(hidden.subject()).isEqualTo("Zażółć");
        assertThat(hidden.labelIds()).contains("INBOX", "UNREAD");
        var message = hidden.messages().getFirst();
        assertThat(message.from().email()).isEqualTo("jan@example.org");
        assertThat(message.from().name()).isEqualTo("Jan Kowalski");
        assertThat(message.unread()).isTrue();
        assertThat(message.text()).isEqualTo("Witaj");
        assertThat(message.html()).doesNotContain("onclick").doesNotContain("t.example")
            .contains("/mailbox/messages/m1/attachments/AT1");
        assertThat(message.hasRemoteImages()).isTrue();
        assertThat(message.attachments()).hasSize(2);
        assertThat(message.attachments().get(0).inline()).isTrue();
        assertThat(message.attachments().get(0).contentId()).isEqualTo("logo");
        assertThat(message.attachments().get(1).filename()).isEqualTo("umowa.pdf");
        assertThat(message.attachments().get(1).inline()).isFalse();
        assertThat(message.headers().messageId()).isEqualTo("<m1@example.org>");
        assertThat(message.date()).isEqualTo("2025-12-01T00:00:00Z");

        ThreadDetail shown = service.thread(7, "t1", ImageMode.SHOW);

        assertThat(shown.messages().getFirst().html().replace("&#61;", "=").replace("&amp;", "&"))
            .contains("/mailbox/image?u=https%3A%2F%2Ft.example%2Fp.gif&s=");
    }

    @Test
    void threadListUsesMetadataAndPaging() {
        GMAIL.stubFor(get(urlPathEqualTo(API + "/threads")).willReturn(aResponse().withHeader("Content-Type", "application/json")
            .withBody("{\"threads\":[{\"id\":\"t1\",\"snippet\":\"Witaj\",\"historyId\":\"5\"}],\"nextPageToken\":\"NEXT\"}")));
        GMAIL.stubFor(get(urlPathEqualTo(API + "/threads/t1")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json").withBody(threadJson())));

        ThreadPage page = service.threads(7, "INBOX", "from:jan", null, 50);

        assertThat(page.nextPageToken()).isEqualTo("NEXT");
        var thread = page.threads().getFirst();
        assertThat(thread.subject()).isEqualTo("Zażółć");
        assertThat(thread.snippet()).isEqualTo("Witaj");
        assertThat(thread.unread()).isTrue();
        assertThat(thread.hasAttachments()).isTrue();
        assertThat(thread.messageCount()).isEqualTo(1);
        assertThat(thread.participants()).isEqualTo(1);
        GMAIL.verify(com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor(urlPathEqualTo(API + "/threads"))
            .withQueryParam("labelIds", equalTo("INBOX")).withQueryParam("q", equalTo("from:jan"))
            .withHeader("Authorization", equalTo("Bearer tok")));

        service.threads(7, "INBOX", "from:jan", null, 50);
        GMAIL.verify(1, com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor(urlPathEqualTo(API + "/threads/t1")));
    }

    @Test
    void labelsKeepSystemOrderAndCounts() {
        GMAIL.stubFor(get(urlPathEqualTo(API + "/labels")).willReturn(aResponse().withHeader("Content-Type", "application/json")
            .withBody("{\"labels\":[{\"id\":\"TRASH\",\"name\":\"TRASH\",\"type\":\"system\"},{\"id\":\"CATEGORY_SOCIAL\",\"name\":\"x\",\"type\":\"system\"},"
                + "{\"id\":\"Label_1\",\"name\":\"Zarząd\",\"type\":\"user\"},{\"id\":\"INBOX\",\"name\":\"INBOX\",\"type\":\"system\"}]}")));
        GMAIL.stubFor(get(urlPathEqualTo(API + "/labels/INBOX")).willReturn(aResponse().withHeader("Content-Type", "application/json")
            .withBody("{\"threadsUnread\":4,\"threadsTotal\":20}")));
        GMAIL.stubFor(get(urlPathEqualTo(API + "/labels/TRASH")).willReturn(aResponse().withHeader("Content-Type", "application/json")
            .withBody("{\"threadsUnread\":0,\"threadsTotal\":2}")));
        GMAIL.stubFor(get(urlPathEqualTo(API + "/labels/Label_1")).willReturn(aResponse().withHeader("Content-Type", "application/json")
            .withBody("{\"threadsUnread\":1,\"threadsTotal\":3}")));

        List<Label> labels = service.labels(7);

        assertThat(labels).extracting(Label::id).containsExactly("INBOX", "TRASH", "Label_1");
        assertThat(labels.getFirst().unread()).isEqualTo(4);
        assertThat(labels.getFirst().total()).isEqualTo(20);
    }

    @Test
    void missingGrantGivesGrantRequired() {
        assertThatThrownBy(() -> service.labels(8)).isInstanceOfSatisfying(MailboxException.class,
            e -> assertThat(e.getCode()).isEqualTo("GOOGLE_GRANT_REQUIRED"));
    }

    @Test
    void googleErrorsAreMapped() {
        GMAIL.stubFor(get(urlPathEqualTo(API + "/threads/a1")).willReturn(aResponse().withStatus(429)));
        GMAIL.stubFor(get(urlPathEqualTo(API + "/threads/a2")).willReturn(aResponse().withStatus(401)));
        GMAIL.stubFor(get(urlPathEqualTo(API + "/threads/a3")).willReturn(aResponse().withStatus(404)));
        GMAIL.stubFor(get(urlPathEqualTo(API + "/threads/a4")).willReturn(aResponse().withStatus(403)
            .withHeader("Content-Type", "application/json")
            .withBody("{\"error\":{\"errors\":[{\"reason\":\"userRateLimitExceeded\"}]}}")));

        assertThatThrownBy(() -> service.thread(7, "a1", ImageMode.HIDE)).isInstanceOfSatisfying(MailboxException.class,
            e -> assertThat(e.getCode()).isEqualTo("MAILBOX_THROTTLED"));
        assertThatThrownBy(() -> service.thread(7, "a2", ImageMode.HIDE)).isInstanceOfSatisfying(MailboxException.class,
            e -> assertThat(e.getCode()).isEqualTo("GOOGLE_GRANT_REQUIRED"));
        assertThatThrownBy(() -> service.thread(7, "a3", ImageMode.HIDE)).isInstanceOfSatisfying(MailboxException.class,
            e -> assertThat(e.getKind()).isEqualTo(MailboxException.Kind.NOT_FOUND));
        assertThatThrownBy(() -> service.thread(7, "a4", ImageMode.HIDE)).isInstanceOfSatisfying(MailboxException.class,
            e -> assertThat(e.getCode()).isEqualTo("MAILBOX_THROTTLED"));
    }

    @Test
    void identifiersAreValidatedBeforeAnyCall() {
        assertThatThrownBy(() -> service.thread(7, "../labels", ImageMode.HIDE)).isInstanceOf(MailboxException.class);
        assertThatThrownBy(() -> service.trash(7, "a/b")).isInstanceOf(MailboxException.class);
        assertThatThrownBy(() -> service.deleteDraft(7, "x?y")).isInstanceOf(MailboxException.class);
        assertThat(GMAIL.getAllServeEvents()).isEmpty();
    }

    @Test
    void modifyAndTrashCallGmail() {
        GMAIL.stubFor(post(urlPathEqualTo(API + "/threads/t1/modify")).willReturn(aResponse().withBody("{}")));
        GMAIL.stubFor(post(urlPathEqualTo(API + "/threads/t1/trash")).willReturn(aResponse().withBody("{}")));
        GMAIL.stubFor(post(urlPathEqualTo(API + "/threads/t1/untrash")).willReturn(aResponse().withBody("{}")));

        service.modify(7, "t1", new ModifyRequest(List.of("STARRED"), List.of("UNREAD")));
        service.trash(7, "t1");
        service.untrash(7, "t1");

        LoggedRequest modify = GMAIL.findAll(postRequestedFor(urlPathEqualTo(API + "/threads/t1/modify"))).getFirst();
        JsonNode body = JSON.readTree(modify.getBodyAsString());
        assertThat(body.path("addLabelIds").get(0).asString()).isEqualTo("STARRED");
        assertThat(body.path("removeLabelIds").get(0).asString()).isEqualTo("UNREAD");
        GMAIL.verify(postRequestedFor(urlPathEqualTo(API + "/threads/t1/trash")));
        GMAIL.verify(postRequestedFor(urlPathEqualTo(API + "/threads/t1/untrash")));
    }

    private void stubSendAs() {
        GMAIL.stubFor(get(urlPathEqualTo(API + "/settings/sendAs")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json").withBody("{\"sendAs\":["
                + "{\"sendAsEmail\":\"zk@mlodzirazem.org\",\"displayName\":\"Zarząd Krajowy\",\"verificationStatus\":\"accepted\"},"
                + "{\"sendAsEmail\":\"me@mlodzirazem.org\",\"displayName\":\"\",\"isPrimary\":true},"
                + "{\"sendAsEmail\":\"pending@mlodzirazem.org\",\"verificationStatus\":\"pending\"}]}")));
    }

    @Test
    void sendersListsVerifiedAliasesWithPrimaryFirst() {
        stubSendAs();

        List<Sender> senders = service.senders(7);

        assertThat(senders).extracting(Sender::email).containsExactly("me@mlodzirazem.org", "zk@mlodzirazem.org");
        assertThat(senders.getFirst().primary()).isTrue();
        assertThat(senders.get(1).name()).isEqualTo("Zarząd Krajowy");
    }

    @Test
    void messageIsSentFromAVerifiedAliasOnly() throws Exception {
        stubSendAs();
        GMAIL.stubFor(post(urlPathEqualTo(API + "/messages/send")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json").withBody("{\"id\":\"m9\",\"threadId\":\"t1\"}")));

        service.send(7, new SendRequest(List.of("jan@example.org"), null, null, "Temat", null, "treść", null, null, null,
            null, null, "ZK@mlodzirazem.org"), List.of());

        LoggedRequest sent = GMAIL.findAll(postRequestedFor(urlPathEqualTo(API + "/messages/send"))).getFirst();
        MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()),
            new ByteArrayInputStream(Base64.getUrlDecoder().decode(JSON.readTree(sent.getBodyAsString()).path("raw").asString())));
        assertThat(mime.getFrom()[0].toString()).contains("zk@mlodzirazem.org").contains("Zarz");

        assertThatThrownBy(() -> service.send(7, new SendRequest(List.of("jan@example.org"), null, null, "Temat", null,
            "treść", null, null, null, null, null, "stranger@example.org"), List.of()))
            .isInstanceOf(MailboxException.class);
        assertThatThrownBy(() -> service.send(7, new SendRequest(List.of("jan@example.org"), null, null, "Temat", null,
            "treść", null, null, null, null, null, "pending@mlodzirazem.org"), List.of()))
            .isInstanceOf(MailboxException.class);
    }

    @Test
    void allMailPseudoLabelSearchesWithoutALabelRestriction() {
        GMAIL.stubFor(get(urlPathEqualTo(API + "/threads")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json").withBody("{\"threads\":[]}")));

        service.threads(7, "ALL", "to:zk@mlodzirazem.org", null, 40);

        GMAIL.verify(com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor(urlPathEqualTo(API + "/threads"))
            .withQueryParam("q", equalTo("to:zk@mlodzirazem.org"))
            .withoutQueryParam("labelIds"));
    }

    @Test
    void replyIsSentAsMimeInTheSameThreadAndAudited() throws Exception {
        GMAIL.stubFor(post(urlPathEqualTo(API + "/messages/send")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json").withBody("{\"id\":\"m9\",\"threadId\":\"t1\"}")));
        GMAIL.stubFor(com.github.tomakehurst.wiremock.client.WireMock.delete(urlPathEqualTo(API + "/drafts/d1"))
            .willReturn(aResponse().withStatus(204)));
        SendRequest request = new SendRequest(List.of("jan@example.org"), List.of(), List.of("hidden@example.org"),
            "Re: Zażółć", "<p>Dziękuję</p>", null, "t1", "<m1@example.org>", "<m1@example.org>", "d1");

        SendResult result = service.send(7, request, List.of(new org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.OutgoingAttachment("a.txt", "text/plain", new byte[]{1})));

        assertThat(result.id()).isEqualTo("m9");
        assertThat(result.threadId()).isEqualTo("t1");
        LoggedRequest sent = GMAIL.findAll(postRequestedFor(urlPathEqualTo(API + "/messages/send"))).getFirst();
        JsonNode body = JSON.readTree(sent.getBodyAsString());
        assertThat(body.path("threadId").asString()).isEqualTo("t1");
        MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()),
            new ByteArrayInputStream(Base64.getUrlDecoder().decode(body.path("raw").asString())));
        assertThat(mime.getHeader("In-Reply-To", null)).isEqualTo("<m1@example.org>");
        assertThat(mime.getHeader("References", null)).isEqualTo("<m1@example.org>");
        assertThat(mime.getFrom()[0].toString()).isEqualTo("me@mlodzirazem.org");
        GMAIL.verify(com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor(urlPathEqualTo(API + "/drafts/d1")));

        ArgumentCaptor<AuditPayload> payload = ArgumentCaptor.forClass(AuditPayload.class);
        Mockito.verify(audit).record(eq("MAIL_SENT"), payload.capture());
        assertThat(payload.getValue().ids()).containsEntry("memberId", 7L).containsEntry("recipients", 2L)
            .containsEntry("attachments", 1L);
        assertThat(payload.getValue().toString()).doesNotContain("example.org");
    }

    @Test
    void largeMessagesUseTheMultipartUpload() {
        GMAIL.stubFor(post(urlPathEqualTo("/upload" + API + "/messages/send")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json").withBody("{\"id\":\"m2\",\"threadId\":\"t2\"}")));
        SendRequest request = new SendRequest(List.of("jan@example.org"), null, null, "Duży", null, "treść", "t2", null, null, null);
        var file = new org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.OutgoingAttachment("big.bin",
            "application/octet-stream", new byte[GmailClient.INLINE_SEND_LIMIT + 1024]);

        SendResult result = service.send(7, request, List.of(file));

        assertThat(result.id()).isEqualTo("m2");
        LoggedRequest sent = GMAIL.findAll(postRequestedFor(urlPathEqualTo("/upload" + API + "/messages/send"))).getFirst();
        assertThat(sent.getQueryParams().get("uploadType").firstValue()).isEqualTo("multipart");
        assertThat(sent.getHeader("Content-Type")).startsWith("multipart/related");
        assertThat(new String(sent.getBody(), StandardCharsets.ISO_8859_1)).contains("\"threadId\":\"t2\"")
            .contains("Content-Type: message/rfc822");
    }

    @Test
    void attachmentIsStreamedWithItsMimeMetadata() {
        GMAIL.stubFor(get(urlPathEqualTo(API + "/messages/m1")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json").withBody(JSON.writeValueAsString(
                JSON.readTree(threadJson()).path("messages").get(0)))));
        GMAIL.stubFor(get(urlPathEqualTo(API + "/messages/m1/attachments/AT2")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json").withBody("{\"size\":3,\"data\":\"" + Base64.getUrlEncoder().encodeToString(new byte[]{9, 8, 7}) + "\"}")));

        AttachmentContent content = service.attachment(7, "m1", "AT2");

        assertThat(content.filename()).isEqualTo("umowa.pdf");
        assertThat(content.mimeType()).isEqualTo("application/pdf");
        assertThat(content.data()).containsExactly(9, 8, 7);
    }

    @Test
    void unreadReadsTheInboxLabel() {
        GMAIL.stubFor(get(urlPathEqualTo(API + "/labels/INBOX")).willReturn(aResponse().withHeader("Content-Type", "application/json")
            .withBody("{\"threadsUnread\":12}")));

        assertThat(service.unread(7).inbox()).isEqualTo(12);
        Mockito.verify(tokens, Mockito.atLeastOnce()).access(anyLong(), any());
    }

    @Test
    void unreadIsCachedUntilInvalidated() {
        GMAIL.stubFor(get(urlPathEqualTo(API + "/labels/INBOX")).willReturn(aResponse().withHeader("Content-Type", "application/json")
            .withBody("{\"threadsUnread\":3}")));

        service.unread(7);
        service.unread(7);
        GMAIL.verify(1, com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor(urlPathEqualTo(API + "/labels/INBOX")));

        service.invalidate(7);
        service.unread(7);
        GMAIL.verify(2, com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor(urlPathEqualTo(API + "/labels/INBOX")));
    }

    private static void stubMessageWithAttachment() {
        GMAIL.stubFor(get(urlPathEqualTo(API + "/messages/m1")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json").withBody(JSON.writeValueAsString(
                JSON.readTree(threadJson()).path("messages").get(0)))));
        GMAIL.stubFor(get(urlPathEqualTo(API + "/messages/m1/attachments/AT2")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json").withBody("{\"size\":3,\"data\":\""
                + Base64.getUrlEncoder().encodeToString(new byte[]{9, 8, 7}) + "\"}")));
    }

    @Test
    void aForwardKeepsTheAttachmentsOfTheOriginalMessage() throws Exception {
        stubMessageWithAttachment();
        GMAIL.stubFor(post(urlPathEqualTo(API + "/messages/send")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json").withBody("{\"id\":\"m5\",\"threadId\":\"t5\"}")));
        SendRequest request = new SendRequest(List.of("jan@example.org"), null, null, "Fwd: umowa", null, "w załączniku",
            null, null, null, null, List.of(new org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.AttachmentRef(
                "m1", "AT2")));

        service.send(7, request, List.of());

        LoggedRequest sent = GMAIL.findAll(postRequestedFor(urlPathEqualTo(API + "/messages/send"))).getFirst();
        String raw = new String(Base64.getUrlDecoder().decode(JSON.readTree(sent.getBodyAsString()).path("raw").asString()),
            StandardCharsets.ISO_8859_1);
        assertThat(raw).contains("umowa.pdf").contains("application/pdf");
    }

    @Test
    void aDraftIsFoundByItsMessageWithItsAttachments() {
        stubMessageWithAttachment();
        GMAIL.stubFor(get(urlPathEqualTo(API + "/drafts")).willReturn(aResponse()
            .withHeader("Content-Type", "application/json")
            .withBody("{\"drafts\":[{\"id\":\"d0\",\"message\":{\"id\":\"m0\",\"threadId\":\"t0\"}},"
                + "{\"id\":\"d1\",\"message\":{\"id\":\"m1\",\"threadId\":\"t1\"}}]}")));

        var draft = service.draftOfMessage(7, "m1");

        assertThat(draft.id()).isEqualTo("d1");
        assertThat(draft.threadId()).isEqualTo("t1");
        assertThat(draft.attachments()).extracting(a -> a.filename()).containsExactly("umowa.pdf");
    }
}
