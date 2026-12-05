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

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeUtility;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Address;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.AttachmentView;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ImageMode;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.MessageHeaders;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.MessageView;
import tools.jackson.databind.JsonNode;

import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class GmailMessageParser {
    static final String PART_PREFIX = "part:";
    private static final Pattern CHARSET = Pattern.compile("(?i)charset\\s*=\\s*\"?([A-Za-z0-9_.:+-]+)");

    private GmailMessageParser() {
    }

    record Body(@Nullable String html, String text, List<AttachmentView> attachments) {
    }

    static Body body(JsonNode payload, BiFunction<String, String, byte[]> loader, String messageId) {
        StringBuilder html = new StringBuilder();
        StringBuilder text = new StringBuilder();
        List<AttachmentView> attachments = new ArrayList<>();
        walk(payload, "0", html, text, attachments, loader, messageId);

        return new Body(html.isEmpty() ? null : html.toString(), text.toString(), attachments);
    }

    private static void walk(JsonNode part, String path, StringBuilder html, StringBuilder text,
                             List<AttachmentView> attachments, BiFunction<String, String, byte[]> loader,
                             String messageId) {
        String mime = part.path("mimeType").asString("").toLowerCase(Locale.ROOT);
        JsonNode children = part.path("parts");

        if (mime.startsWith("multipart/") || (children.isArray() && !children.isEmpty())) {
            int index = 0;

            for (JsonNode child : children) {
                walk(child, path + "." + index++, html, text, attachments, loader, messageId);
            }

            return;
        }

        String filename = part.path("filename").asString("");
        String disposition = header(part, "Content-Disposition").toLowerCase(Locale.ROOT);
        String contentId = stripAngle(header(part, "Content-ID"));
        JsonNode body = part.path("body");
        String attachmentId = body.path("attachmentId").asString("");
        boolean textual = mime.equals("text/plain") || mime.equals("text/html");
        boolean asAttachment = !filename.isEmpty() || disposition.startsWith("attachment") || !textual;

        if (!asAttachment) {
            byte[] data = body.has("data") && !body.path("data").asString("").isEmpty()
                ? GmailClient.decode(body.path("data").asString(""))
                : attachmentId.isEmpty() ? new byte[0] : loader.apply(messageId, attachmentId);
            String decoded = new String(data, charset(header(part, "Content-Type")));

            if (mime.equals("text/html")) {
                html.append(decoded);
            } else {
                if (!text.isEmpty()) {
                    text.append("\n\n");
                }

                text.append(decoded);
            }

            return;
        }

        if (attachmentId.isEmpty() && !body.has("data")) {
            return;
        }

        String id = attachmentId.isEmpty() ? PART_PREFIX + part.path("partId").asString(path) : attachmentId;
        String name = filename.isEmpty() ? defaultName(mime, attachments.size()) : decodeWord(filename);
        boolean inline = disposition.startsWith("inline") || (!contentId.isEmpty() && !disposition.startsWith("attachment"));

        attachments.add(new AttachmentView(id, name, mime.isEmpty() ? "application/octet-stream" : mime,
            body.path("size").asLong(0), inline, contentId.isEmpty() ? null : contentId));
    }

    static MessageView view(JsonNode message, ImageMode mode, BiFunction<String, String, byte[]> loader,
                            Function<String, String> imageUrl) {
        String id = message.path("id").asString();
        JsonNode payload = message.path("payload");
        Body body = body(payload, loader, id);
        Map<String, String> cids = new HashMap<>();

        for (AttachmentView attachment : body.attachments()) {
            if (attachment.contentId() != null) {
                cids.put(attachment.contentId(), attachmentUrl(id, attachment.id()));
            }
        }

        MailHtmlSanitizer.Result clean = body.html() == null
            ? new MailHtmlSanitizer.Result("", false)
            : MailHtmlSanitizer.sanitize(body.html(), mode, cids::get, imageUrl);
        List<String> labels = labels(message);

        return new MessageView(
            id,
            first(addresses(payload, "From")),
            addresses(payload, "To"),
            addresses(payload, "Cc"),
            date(message, payload),
            labels.contains("UNREAD"),
            labels.contains("STARRED"),
            body.html() == null ? null : clean.html(),
            body.text(),
            clean.hasRemoteImages(),
            body.attachments(),
            new MessageHeaders(blankToNull(header(payload, "Message-ID")),
                blankToNull(header(payload, "References")), blankToNull(header(payload, "In-Reply-To")))
        );
    }

    static String attachmentUrl(String messageId, String attachmentId) {
        return "/mailbox/messages/" + URLEncoder.encode(messageId, StandardCharsets.UTF_8) + "/attachments/"
            + URLEncoder.encode(attachmentId, StandardCharsets.UTF_8).replace("+", "%20");
    }

    static List<String> labels(JsonNode message) {
        List<String> labels = new ArrayList<>();

        for (JsonNode label : message.path("labelIds")) {
            labels.add(label.asString());
        }

        return labels;
    }

    static String header(JsonNode part, String name) {
        for (JsonNode header : part.path("headers")) {
            if (header.path("name").asString("").equalsIgnoreCase(name)) {
                return header.path("value").asString("");
            }
        }

        return "";
    }

    static String subject(JsonNode payload) {
        return decodeWord(header(payload, "Subject"));
    }

    static List<Address> addresses(JsonNode payload, String name) {
        String value = header(payload, name);

        if (value.isBlank()) {
            return List.of();
        }

        List<Address> out = new ArrayList<>();

        try {
            for (InternetAddress address : InternetAddress.parseHeader(value, false)) {
                out.add(new Address(address.getPersonal() == null ? "" : address.getPersonal(),
                    address.getAddress() == null ? "" : address.getAddress()));
            }
        } catch (jakarta.mail.internet.AddressException e) {
            out.add(new Address("", value.strip()));
        }

        return out;
    }

    static Address first(List<Address> addresses) {
        return addresses.isEmpty() ? new Address("", "") : addresses.getFirst();
    }

    static @Nullable String date(JsonNode message, JsonNode payload) {
        String internal = message.path("internalDate").asString("");

        if (!internal.isEmpty()) {
            try {
                return Instant.ofEpochMilli(Long.parseLong(internal)).toString();
            } catch (NumberFormatException ignored) {
            }
        }

        return null;
    }

    private static String decodeWord(String value) {
        try {
            return MimeUtility.decodeText(value);
        } catch (java.io.UnsupportedEncodingException e) {
            return value;
        }
    }

    private static Charset charset(String contentType) {
        Matcher matcher = CHARSET.matcher(contentType);

        if (matcher.find()) {
            try {
                return Charset.forName(matcher.group(1));
            } catch (RuntimeException ignored) {
            }
        }

        return StandardCharsets.UTF_8;
    }

    private static String stripAngle(String value) {
        String v = value.strip();

        return v.startsWith("<") && v.endsWith(">") ? v.substring(1, v.length() - 1) : v;
    }

    private static String defaultName(String mime, int index) {
        String ext = mime.contains("/") ? mime.substring(mime.indexOf('/') + 1) : "bin";

        return "attachment-" + (index + 1) + "." + ext.replaceAll("[^a-z0-9]", "");
    }

    private static @Nullable String blankToNull(String value) {
        return value.isBlank() ? null : value.strip();
    }
}
