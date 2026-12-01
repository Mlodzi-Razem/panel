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

import lombok.extern.slf4j.Slf4j;
import org.mlodzirazem.panel.services.panelapi.directory.api.GoogleDelegatedToken;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailMessage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * {@code POST /gmail/v1/users/{sender}/messages/send} with a token that acts as the sender mailbox (service account,
 * domain-wide delegation, scope {@code gmail.send}). The message goes as a base64url RFC 5322 document: UTF-8
 * plain-text body (base64 transfer encoding) and an RFC 2047 encoded subject. Like {@link GraphMailSender} it never
 * throws for a delivery problem; the error code is Google's {@code error.status} (for example
 * {@code RESOURCE_EXHAUSTED} for 429, {@code PERMISSION_DENIED}) or {@code HTTP_<status>} / {@code UNREACHABLE} /
 * {@code TOKEN_FAILED}. Addresses are never logged or put into an error code.
 *
 * <p>{@link MailMessage} carries a plain-text body and optionally an HTML alternative (multipart/alternative); there is no attachment.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "panel.mail.provider", havingValue = "gmail")
class GmailMailSender implements MailTransport {
    static final String SCOPE = "https://www.googleapis.com/auth/gmail.send";
    static final String DEFAULT_URL = "https://gmail.googleapis.com";

    private static final Pattern SAFE_CODE = Pattern.compile("[A-Za-z0-9_.-]{1,64}");
    private static final Pattern ADDRESS = Pattern.compile("[^\\s<>\"(),;:\\\\\\[\\]@\\p{Cntrl}]+@[^\\s<>\"(),;:\\\\\\[\\]@\\p{Cntrl}]+");
    private static final int ENCODED_WORD_BYTES = 45;
    private static final String CRLF = "\r\n";

    private final GoogleDelegatedToken token;
    private final RestClient restClient;
    private final String baseUrl;

    @Autowired
    GmailMailSender(GoogleDelegatedToken token) {
        this(token, RestClient.builder().requestFactory(timeouts()).build(), DEFAULT_URL);
    }

    GmailMailSender(GoogleDelegatedToken token, RestClient restClient, String baseUrl) {
        this.token = token;
        this.restClient = restClient;
        this.baseUrl = baseUrl;
    }

    @Override
    public boolean configured() {
        return token.configured();
    }

    @Override
    public Result send(String sender, MailMessage message) {
        if (!validAddress(sender) || !validAddress(message.recipient())
            || (message.replyTo() != null && !validAddress(message.replyTo()))) {
            return new Result(false, "INVALID_ADDRESS");
        }

        String raw = Base64.getUrlEncoder().encodeToString(mime(sender, message).getBytes(StandardCharsets.US_ASCII));

        try {
            String bearer = token.bearer(sender, SCOPE);

            restClient.post()
                .uri(baseUrl + "/gmail/v1/users/{sender}/messages/send", sender)
                .header("Authorization", "Bearer " + bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("raw", raw))
                .retrieve()
                .toBodilessEntity();

            return Result.SENT;
        } catch (RestClientResponseException e) {
            return new Result(false, errorCode(e));
        } catch (RestClientException e) {
            return new Result(false, "UNREACHABLE");
        } catch (IllegalStateException e) {
            return new Result(false, "TOKEN_FAILED");
        }
    }

    /**
     * The RFC 5322 message, pure ASCII (every non-ASCII octet is base64 or inside an encoded word).
     */
    static String mime(String sender, MailMessage message) {
        StringBuilder out = new StringBuilder();
        out.append("From: ").append(sender).append(CRLF);
        out.append("To: ").append(message.recipient()).append(CRLF);
        if (message.replyTo() != null) {
            out.append("Reply-To: ").append(message.replyTo()).append(CRLF);
        }
        out.append("Subject: ").append(encodeSubject(message.subject())).append(CRLF);
        out.append("MIME-Version: 1.0").append(CRLF);

        if (message.htmlBody() == null) {
            appendPart(out, "text/plain", message.textBody());

            return out.toString();
        }

        String boundary = "=_panel_" + Integer.toHexString((message.recipient() + message.subject()).hashCode())
            + Integer.toHexString(message.htmlBody().hashCode());
        out.append("Content-Type: multipart/alternative; boundary=\"").append(boundary).append('"').append(CRLF).append(CRLF);
        out.append("--").append(boundary).append(CRLF);
        appendPart(out, "text/plain", message.textBody());
        out.append("--").append(boundary).append(CRLF);
        appendPart(out, "text/html", message.htmlBody());
        out.append("--").append(boundary).append("--").append(CRLF);

        return out.toString();
    }

    private static void appendPart(StringBuilder out, String type, String content) {
        out.append("Content-Type: ").append(type).append("; charset=UTF-8").append(CRLF);
        out.append("Content-Transfer-Encoding: base64").append(CRLF).append(CRLF);
        out.append(new String(Base64.getMimeEncoder(76, CRLF.getBytes(StandardCharsets.US_ASCII))
            .encode(content.getBytes(StandardCharsets.UTF_8)), StandardCharsets.US_ASCII)).append(CRLF);
    }

    /**
     * RFC 2047 encoded words ({@code =?UTF-8?B?...?=}, at most 75 characters each, split between code points) unless
     * the subject is short printable ASCII; line breaks are removed so a subject can never add a header.
     */
    static String encodeSubject(String subject) {
        String clean = subject.replaceAll("[\\r\\n]+", " ").strip();

        if (clean.length() <= 60 && clean.chars().allMatch(c -> c >= 0x20 && c < 0x7f)) {
            return clean;
        }

        StringBuilder words = new StringBuilder();
        StringBuilder chunk = new StringBuilder();
        int chunkBytes = 0;

        for (int i = 0; i < clean.length(); ) {
            int cp = clean.codePointAt(i);
            String ch = new String(Character.toChars(cp));
            int bytes = ch.getBytes(StandardCharsets.UTF_8).length;

            if (chunkBytes + bytes > ENCODED_WORD_BYTES) {
                appendWord(words, chunk);
                chunk.setLength(0);
                chunkBytes = 0;
            }

            chunk.append(ch);
            chunkBytes += bytes;
            i += Character.charCount(cp);
        }

        appendWord(words, chunk);

        return words.toString();
    }

    private static void appendWord(StringBuilder words, CharSequence chunk) {
        if (chunk.isEmpty()) {
            return;
        }

        if (!words.isEmpty()) {
            words.append(CRLF).append(' ');
        }

        words.append("=?UTF-8?B?")
            .append(Base64.getEncoder().encodeToString(chunk.toString().getBytes(StandardCharsets.UTF_8)))
            .append("?=");
    }

    private static boolean validAddress(String address) {
        return ADDRESS.matcher(address).matches();
    }

    private static String errorCode(RestClientResponseException e) {
        try {
            Map<?, ?> parsed = e.getResponseBodyAs(Map.class);
            if (parsed != null && parsed.get("error") instanceof Map<?, ?> error
                && error.get("status") instanceof String status && SAFE_CODE.matcher(status).matches()) {
                return status;
            }
        } catch (RuntimeException ignored) {
            // not JSON: fall back to the status
        }

        return "HTTP_" + e.getStatusCode().value();
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(15));
        return factory;
    }
}
