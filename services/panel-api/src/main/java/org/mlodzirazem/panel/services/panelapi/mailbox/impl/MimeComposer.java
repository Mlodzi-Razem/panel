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

import jakarta.activation.DataHandler;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxException;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ImageMode;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.OutgoingAttachment;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.SendRequest;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;

final class MimeComposer {
    static final int MAX_RECIPIENTS = 100;
    static final long MAX_ATTACHMENT_BYTES = 25L * 1024 * 1024;
    private static final Session SESSION = session();
    private static final Pattern LINE_BREAKS = Pattern.compile("[\\r\\n]+");

    private MimeComposer() {
    }

    record Composed(byte[] bytes, int recipients, int attachments) {
    }

    static Composed compose(String from, SendRequest request, List<OutgoingAttachment> files, boolean requireRecipients) {
        return compose(from, null, request, files, requireRecipients);
    }

    static Composed compose(String from, @Nullable String fromName, SendRequest request, List<OutgoingAttachment> files,
                            boolean requireRecipients) {
        List<String> to = list(request.to());
        List<String> cc = list(request.cc());
        List<String> bcc = list(request.bcc());
        int recipients = to.size() + cc.size() + bcc.size();

        if (requireRecipients && recipients == 0) {
            throw MailboxException.invalid("NO_RECIPIENTS", "At least one recipient is required");
        }

        if (recipients > MAX_RECIPIENTS) {
            throw MailboxException.invalid("TOO_MANY_RECIPIENTS", "Too many recipients");
        }

        long total = 0;

        for (OutgoingAttachment file : files) {
            total += file.data().length;
        }

        if (total > MAX_ATTACHMENT_BYTES) {
            throw new MailboxException(MailboxException.Kind.TOO_LARGE, "ATTACHMENTS_TOO_LARGE", "The attachments exceed 25 MB");
        }

        String subject = request.subject() == null ? "" : LINE_BREAKS.matcher(request.subject()).replaceAll(" ").strip();

        if (subject.length() > 900) {
            throw MailboxException.invalid("SUBJECT_TOO_LONG", "The subject is too long");
        }

        try {
            MimeMessage message = new MimeMessage(SESSION);
            message.setFrom(fromName == null || fromName.isBlank()
                ? new InternetAddress(from)
                : new InternetAddress(from, fromName.strip(), "UTF-8"));
            add(message, Message.RecipientType.TO, to);
            add(message, Message.RecipientType.CC, cc);
            add(message, Message.RecipientType.BCC, bcc);
            message.setSubject(subject, "UTF-8");
            message.setSentDate(new Date());
            header(message, "In-Reply-To", request.inReplyTo());
            header(message, "References", request.references());

            String html = request.html() == null || request.html().isBlank() ? null
                : MailHtmlSanitizer.sanitize(request.html(), ImageMode.HIDE, c -> null, u -> u).html();
            String text = request.text() != null && !request.text().isBlank() ? request.text()
                : html == null ? "" : plain(html);

            MimeMultipart body = new MimeMultipart("alternative");
            MimeBodyPart textPart = new MimeBodyPart();
            textPart.setText(text, "UTF-8", "plain");
            body.addBodyPart(textPart);

            if (html != null) {
                MimeBodyPart htmlPart = new MimeBodyPart();
                htmlPart.setText(html, "UTF-8", "html");
                body.addBodyPart(htmlPart);
            }

            if (files.isEmpty()) {
                if (html == null) {
                    message.setText(text, "UTF-8", "plain");
                } else {
                    message.setContent(body);
                }
            } else {
                MimeMultipart mixed = new MimeMultipart("mixed");
                MimeBodyPart content = new MimeBodyPart();
                content.setContent(body);
                mixed.addBodyPart(content);

                for (OutgoingAttachment file : files) {
                    MimeBodyPart part = new MimeBodyPart();
                    String type = file.contentType().isBlank() ? "application/octet-stream" : file.contentType();
                    part.setDataHandler(new DataHandler(new ByteArrayDataSource(file.data(), type)));
                    part.setFileName(fileName(file.filename()));
                    part.setDisposition("attachment");
                    mixed.addBodyPart(part);
                }

                message.setContent(mixed);
            }

            message.saveChanges();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            message.writeTo(out);

            return new Composed(out.toByteArray(), recipients, files.size());
        } catch (MessagingException | IOException e) {
            throw MailboxException.invalid("MESSAGE_INVALID", "The message cannot be composed");
        }
    }

    static String plain(String html) {
        String s = html.replaceAll("(?i)<br\\s*/?>", "\n").replaceAll("(?i)</(p|div|li|tr|h[1-6])>", "\n")
            .replaceAll("<[^>]*>", "");

        return s.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
            .replace("&#34;", "\"").replace("&#39;", "'").replace("&amp;", "&").strip();
    }

    private static void add(MimeMessage message, Message.RecipientType type, List<String> addresses)
        throws MessagingException {
        for (String address : addresses) {
            try {
                InternetAddress[] parsed = InternetAddress.parse(address, true);

                if (parsed.length != 1) {
                    throw MailboxException.invalid("INVALID_ADDRESS", "A recipient address is not valid");
                }

                message.addRecipient(type, parsed[0]);
            } catch (AddressException e) {
                throw MailboxException.invalid("INVALID_ADDRESS", "A recipient address is not valid");
            }
        }
    }

    private static void header(MimeMessage message, String name, @Nullable String value) throws MessagingException {
        if (value != null && !value.isBlank()) {
            message.setHeader(name, LINE_BREAKS.matcher(value).replaceAll(" ").strip());
        }
    }

    private static List<String> list(@Nullable List<String> values) {
        return values == null ? List.of() : values.stream().filter(v -> v != null && !v.isBlank()).toList();
    }

    private static String fileName(String name) {
        String clean = name.replaceAll("[\\p{Cntrl}/\\\\]", "_").strip();

        return clean.isEmpty() ? "attachment" : clean;
    }

    private static Session session() {
        Properties props = new Properties();
        props.put("mail.mime.encodefilename", "true");
        props.put("mail.mime.charset", StandardCharsets.UTF_8.name());

        return Session.getInstance(props);
    }
}
