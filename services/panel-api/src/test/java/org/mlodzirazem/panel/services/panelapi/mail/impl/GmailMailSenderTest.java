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

package org.mlodzirazem.panel.services.panelapi.mail.impl;

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.directory.api.GoogleDelegatedToken;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailMessage;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.never;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GmailMailSenderTest {
    private static final String SEND_URL = "https://gmail.example/gmail/v1/users/panel%40mlodzirazem.org/messages/send";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final FixedToken token = new FixedToken("tok", true);
    private final GmailMailSender sender = new GmailMailSender(token, builder.build(), "https://gmail.example");

    private static final MailMessage MESSAGE = new MailMessage(
        "candidate@example.org", "Your declaration", "Open https://example.org/x/secret-token", "test-purpose", "case:1");

    private static MailMessage polish(String replyTo) {
        return new MailMessage("candidate@example.org", "Zażółć gęślą jaźń: potwierdzenie zgłoszenia do Młodych Razem",
            "Cześć! Oto Twój link: https://example.org/x/t", "test-purpose", "case:1", replyTo);
    }

    private static String decodeRaw(String body) {
        String raw = (String) JSON.readValue(body, Map.class).get("raw");
        return new String(Base64.getUrlDecoder().decode(raw), StandardCharsets.US_ASCII);
    }

    private static String bodyOf(String mime) {
        String encoded = mime.substring(mime.indexOf("\r\n\r\n") + 4);
        return new String(Base64.getMimeDecoder().decode(encoded), StandardCharsets.UTF_8);
    }

    private static String decodeSubject(String mime) {
        String header = mime.substring(mime.indexOf("Subject: ") + 9);
        header = header.substring(0, header.indexOf("\r\nMIME-Version")).replace("\r\n ", "");
        StringBuilder out = new StringBuilder();
        for (String word : header.split("(?<=\\?=)")) {
            String[] parts = word.split("\\?");
            out.append(new String(Base64.getDecoder().decode(parts[3]), StandardCharsets.UTF_8));
        }
        return out.toString();
    }

    @Test
    void postsARawUtf8MessageAsTheSenderAndTreatsTheOkAsSent() {
        AtomicReference<String> sent = new AtomicReference<>();
        server.expect(requestTo(SEND_URL))
              .andExpect(method(HttpMethod.POST))
              .andExpect(header("Authorization", "Bearer tok"))
              .andExpect(header("Content-Type", MediaType.APPLICATION_JSON_VALUE))
              .andExpect(request -> sent.set(((org.springframework.mock.http.client.MockClientHttpRequest) request).getBodyAsString()))
              .andRespond(withSuccess("{\"id\":\"1\",\"threadId\":\"1\"}", MediaType.APPLICATION_JSON));

        MailTransport.Result result = sender.send("panel@mlodzirazem.org", polish("district@example.org"));

        assertThat(result).isEqualTo(MailTransport.Result.SENT);
        server.verify();
        assertThat(token.requests).containsExactly("panel@mlodzirazem.org|" + GmailMailSender.SCOPE);

        String mime = decodeRaw(sent.get());
        assertThat(mime).isASCII();
        assertThat(mime).startsWith("From: panel@mlodzirazem.org\r\nTo: candidate@example.org\r\n");
        assertThat(mime).contains("Reply-To: district@example.org\r\n", "MIME-Version: 1.0\r\n",
            "Content-Type: text/plain; charset=UTF-8\r\n", "Content-Transfer-Encoding: base64\r\n");
        assertThat(decodeSubject(mime)).isEqualTo("Zażółć gęślą jaźń: potwierdzenie zgłoszenia do Młodych Razem");
        assertThat(bodyOf(mime)).isEqualTo("Cześć! Oto Twój link: https://example.org/x/t");
    }

    @Test
    void shortAsciiSubjectStaysPlainAndReplyToIsOptional() {
        String mime = GmailMailSender.mime("panel@mlodzirazem.org", MESSAGE);

        assertThat(mime).contains("Subject: Your declaration\r\n").doesNotContain("Reply-To");
        assertThat(bodyOf(mime)).isEqualTo(MESSAGE.textBody());
    }

    @Test
    void encodedWordsStayWithinSeventyFiveCharactersAndNeverSplitACharacter() {
        String subject = "Zażółć gęślą jaźń ".repeat(8) + "😀".repeat(20);

        String encoded = GmailMailSender.encodeSubject(subject);

        for (String line : encoded.split("\r\n ")) {
            assertThat(line).hasSizeLessThanOrEqualTo(75).startsWith("=?UTF-8?B?").endsWith("?=");
        }
        assertThat(decodeSubject("Subject: " + encoded + "\r\nMIME-Version")).isEqualTo(subject.strip());
    }

    @Test
    void aSubjectCannotInjectAHeader() {
        String mime = GmailMailSender.mime("panel@mlodzirazem.org", new MailMessage("a@example.org",
            "Hi\r\nBcc: x@example.org", "B", "p", "r"));

        assertThat(mime).doesNotContain("\r\nBcc:");
    }

    @Test
    void refusesAnAddressThatCouldInjectAHeaderWithoutCallingGoogle() {
        server.expect(never(), requestTo(SEND_URL)).andRespond(withStatus(HttpStatus.OK));

        assertThat(sender.send("panel@mlodzirazem.org",
            new MailMessage("a@example.org\r\nBcc: b@example.org", "S", "B", "p", "r")))
            .isEqualTo(new MailTransport.Result(false, "INVALID_ADDRESS"));
        assertThat(sender.send("panel@mlodzirazem.org",
            new MailMessage("a@example.org", "S", "B", "p", "r", "x y@example.org")).errorCode())
            .isEqualTo("INVALID_ADDRESS");
        server.verify();
    }

    @Test
    void capturesTheGoogleErrorStatusAsTheCode() {
        server.expect(requestTo(SEND_URL))
              .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).contentType(MediaType.APPLICATION_JSON)
                  .body("{\"error\":{\"code\":429,\"message\":\"Quota for candidate@example.org\",\"status\":\"RESOURCE_EXHAUSTED\"}}"));

        MailTransport.Result result = sender.send("panel@mlodzirazem.org", MESSAGE);

        assertThat(result).isEqualTo(new MailTransport.Result(false, "RESOURCE_EXHAUSTED"));
    }

    @Test
    void fallsBackToTheHttpStatusForServerErrorsAndUnsafeCodes() {
        server.expect(requestTo(SEND_URL))
              .andRespond(withStatus(HttpStatus.BAD_GATEWAY).contentType(MediaType.TEXT_PLAIN).body("upstream down"));
        assertThat(sender.send("panel@mlodzirazem.org", MESSAGE)).isEqualTo(new MailTransport.Result(false, "HTTP_502"));
        server.reset();

        server.expect(requestTo(SEND_URL))
              .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE).contentType(MediaType.APPLICATION_JSON)
                  .body("{\"error\":{\"status\":\"x y@example.org\"}}"));
        assertThat(sender.send("panel@mlodzirazem.org", MESSAGE).errorCode()).isEqualTo("HTTP_503");
    }

    @Test
    void reportsTokenFailureWithoutThrowingAndWithoutCallingGmail() {
        server.expect(never(), requestTo(SEND_URL)).andRespond(withStatus(HttpStatus.OK));

        GmailMailSender failing = new GmailMailSender(new FixedToken(null, true), builder.build(), "https://gmail.example");

        assertThat(failing.send("panel@mlodzirazem.org", MESSAGE)).isEqualTo(new MailTransport.Result(false, "TOKEN_FAILED"));
        server.verify();
    }

    @Test
    void isConfiguredOnlyWithAServiceAccount() {
        assertThat(sender.configured()).isTrue();
        assertThat(new GmailMailSender(new FixedToken("tok", false), builder.build(), "https://gmail.example").configured())
            .isFalse();
    }

    @Test
    void theProviderPropertyDefaultsToGraphAndRejectsUnknownValues() {
        assertThat(new MailProperties(false, null, null, null, null).provider()).isEqualTo("graph");
        assertThat(new MailProperties(true, " Gmail ", "panel@mlodzirazem.org", null, null, null).provider()).isEqualTo("gmail");
        assertThatThrownBy(() -> new MailProperties(true, "smtp", null, null, null, null))
            .isInstanceOf(IllegalArgumentException.class);
    }

    static final class FixedToken implements GoogleDelegatedToken {
        final List<String> requests = new ArrayList<>();
        private final String value;
        private final boolean ready;

        FixedToken(String value, boolean ready) {
            this.value = value;
            this.ready = ready;
        }

        @Override
        public boolean configured() {
            return ready;
        }

        @Override
        public String bearer(String subject, String scope) {
            requests.add(subject + "|" + scope);
            if (value == null) {
                throw new IllegalStateException("TOKEN_FAILED");
            }
            return value;
        }
    }
}
