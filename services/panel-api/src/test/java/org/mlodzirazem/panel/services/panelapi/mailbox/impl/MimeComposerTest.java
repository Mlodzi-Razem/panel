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

import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxException;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.OutgoingAttachment;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.SendRequest;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MimeComposerTest {
    private static MimeMessage parse(byte[] bytes) throws Exception {
        return new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(bytes));
    }

    private static SendRequest reply() {
        return new SendRequest(List.of("a@example.org"), List.of("c@example.org"), List.of("b@example.org"),
            "Re: Zażółć gęślą jaźń", "<p>Cześć <b>świecie</b></p>", null, "t1",
            "<orig@example.org>", "<root@example.org> <orig@example.org>", null);
    }

    @Test
    void theSenderNameGoesIntoTheFromHeader() throws Exception {
        MimeMessage message = parse(MimeComposer.compose("me@mlodzirazem.org", "Zofia Łącka", reply(), List.of(), true).bytes());

        jakarta.mail.internet.InternetAddress from = (jakarta.mail.internet.InternetAddress) message.getFrom()[0];

        assertThat(from.getAddress()).isEqualTo("me@mlodzirazem.org");
        assertThat(from.getPersonal()).isEqualTo("Zofia Łącka");
    }

    @Test
    void replyCarriesThreadingHeaders() throws Exception {
        MimeComposer.Composed composed = MimeComposer.compose("me@mlodzirazem.org", reply(), List.of(), true);
        MimeMessage message = parse(composed.bytes());

        assertThat(message.getHeader("In-Reply-To", null)).isEqualTo("<orig@example.org>");
        assertThat(message.getHeader("References", null)).isEqualTo("<root@example.org> <orig@example.org>");
        assertThat(message.getSubject()).isEqualTo("Re: Zażółć gęślą jaźń");
        assertThat(message.getFrom()[0].toString()).isEqualTo("me@mlodzirazem.org");
        assertThat(message.getRecipients(Message.RecipientType.TO)).hasSize(1);
        assertThat(message.getRecipients(Message.RecipientType.CC)).hasSize(1);
        assertThat(message.getRecipients(Message.RecipientType.BCC)).hasSize(1);
        assertThat(message.getContentType()).startsWith("multipart/alternative");
        assertThat(composed.recipients()).isEqualTo(3);
        assertThat(composed.attachments()).isZero();
    }

    @Test
    void attachmentsGoIntoMixedMultipartWithUtf8Names() throws Exception {
        List<OutgoingAttachment> files = List.of(new OutgoingAttachment("zażółć.pdf", "application/pdf", new byte[]{1, 2, 3}));
        MimeMessage message = parse(MimeComposer.compose("me@mlodzirazem.org", reply(), files, true).bytes());

        assertThat(message.getContentType()).startsWith("multipart/mixed");
        Multipart mixed = (Multipart) message.getContent();
        Part attachment = mixed.getBodyPart(1);
        assertThat(attachment.getDisposition()).isEqualTo(Part.ATTACHMENT);
        assertThat(jakarta.mail.internet.MimeUtility.decodeText(attachment.getFileName())).isEqualTo("zażółć.pdf");
        assertThat(attachment.getInputStream().readAllBytes()).containsExactly(1, 2, 3);
    }

    @Test
    void headerInjectionIsNeutralised() throws Exception {
        SendRequest request = new SendRequest(List.of("a@example.org"), null, null, "Hi\r\nBcc: evil@example.org",
            null, "text", null, "<x@y>\r\nBcc: evil@example.org", null, null);
        String raw = new String(MimeComposer.compose("me@mlodzirazem.org", request, List.of(), true).bytes());

        assertThat(raw).doesNotContain("\r\nBcc: evil@example.org");
    }

    @Test
    void rejectsInvalidAddressesAndEmptyRecipients() {
        SendRequest bad = new SendRequest(List.of("not an address"), null, null, "s", null, "t", null, null, null, null);
        SendRequest none = new SendRequest(List.of(), null, null, "s", null, "t", null, null, null, null);

        assertThatThrownBy(() -> MimeComposer.compose("me@mlodzirazem.org", bad, List.of(), true))
            .isInstanceOf(MailboxException.class);
        assertThatThrownBy(() -> MimeComposer.compose("me@mlodzirazem.org", none, List.of(), true))
            .isInstanceOf(MailboxException.class);
        assertThat(MimeComposer.compose("me@mlodzirazem.org", none, List.of(), false).recipients()).isZero();
    }

    @Test
    void attachmentsAreLimitedToTwentyFiveMegabytes() {
        List<OutgoingAttachment> files = List.of(new OutgoingAttachment("a.bin", "application/octet-stream",
            new byte[(int) MimeComposer.MAX_ATTACHMENT_BYTES + 1]));

        assertThatThrownBy(() -> MimeComposer.compose("me@mlodzirazem.org", reply(), files, true))
            .isInstanceOfSatisfying(MailboxException.class, e -> assertThat(e.getKind()).isEqualTo(MailboxException.Kind.TOO_LARGE));
    }

    @Test
    void htmlInTheOutgoingMessageIsSanitised() throws Exception {
        SendRequest request = new SendRequest(List.of("a@example.org"), null, null, "s",
            "<p>ok</p><script>alert(1)</script><img src=\"https://t.example/p.gif\">", null, null, null, null, null);
        String raw = new String(MimeComposer.compose("me@mlodzirazem.org", request, List.of(), true).bytes());
        MimeMessage message = parse(raw.getBytes());
        Multipart alternative = (Multipart) message.getContent();
        String html = (String) alternative.getBodyPart(1).getContent();

        assertThat(html).contains("<p>ok</p>").doesNotContain("script").doesNotContain("t.example");
        assertThat((String) alternative.getBodyPart(0).getContent()).isEqualTo("ok");
    }
}
