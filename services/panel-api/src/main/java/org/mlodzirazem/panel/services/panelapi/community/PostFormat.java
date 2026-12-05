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

package org.mlodzirazem.panel.services.panelapi.community;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PostFormat {
    public static final int MAX_BODY = 3000;
    public static final int MAX_OPTIONS = 6;
    public static final int MAX_TOPIC = 40;

    private static final Pattern HEADER = Pattern.compile(
        "^\\[(Dyskusja|Pytanie|Ankieta|Pochwała|Ogłoszenie)]\\s*(?:#([\\p{L}\\p{N}_-]{1," + MAX_TOPIC + "}))?\\s*$");
    private static final Pattern SIGNATURE = Pattern.compile("^— (.{1,60})$");
    private static final String OPTION_PREFIX = "○ ";

    private PostFormat() {
    }

    public record Decoded(
        PostKind kind,
        @Nullable String topic,
        String body,
        List<String> options,
        @Nullable String authorLabel
    ) {
    }

    public static String encode(PostKind kind, @Nullable String topic, String body, List<String> options,
                                @Nullable String authorLabel) {
        StringBuilder text = new StringBuilder("[").append(kind.label()).append(']');
        String cleanTopic = normalizeTopic(topic);

        if (cleanTopic != null) {
            text.append(" #").append(cleanTopic);
        }

        text.append("\n\n").append(body.strip());

        for (String option : options) {
            text.append('\n').append(OPTION_PREFIX).append(option.strip());
        }

        return authorLabel == null || authorLabel.isBlank()
            ? text.toString()
            : text.append("\n\n— ").append(authorLabel).toString();
    }

    public static Decoded decode(String text) {
        List<String> lines = new ArrayList<>(List.of(text.strip().split("\\R", -1)));
        PostKind kind = PostKind.DISCUSSION;
        String topic = null;
        String author = null;

        Matcher header = lines.isEmpty() ? null : HEADER.matcher(lines.getFirst().strip());

        if (header != null && header.matches()) {
            kind = PostKind.byLabel(header.group(1)).orElse(PostKind.DISCUSSION);
            topic = header.group(2) == null ? null : header.group(2).toLowerCase(java.util.Locale.ROOT);
            lines.removeFirst();
        }

        while (!lines.isEmpty() && lines.getLast().isBlank()) {
            lines.removeLast();
        }

        if (!lines.isEmpty()) {
            Matcher signature = SIGNATURE.matcher(lines.getLast().strip());

            if (signature.matches()) {
                author = signature.group(1).strip();
                lines.removeLast();
            }
        }

        List<String> options = new ArrayList<>();
        List<String> body = new ArrayList<>();

        for (String line : lines) {
            if (line.startsWith(OPTION_PREFIX) && kind == PostKind.POLL) {
                options.add(line.substring(OPTION_PREFIX.length()).strip());
            } else {
                body.add(line);
            }
        }

        return new Decoded(kind, topic, String.join("\n", body).strip(), options, author);
    }

    public static @Nullable String normalizeTopic(@Nullable String topic) {
        if (topic == null) {
            return null;
        }

        String cleaned = topic.strip().replaceFirst("^#+", "").toLowerCase(java.util.Locale.ROOT)
            .replaceAll("[^\\p{L}\\p{N}_-]", "");

        if (cleaned.length() > MAX_TOPIC) {
            cleaned = cleaned.substring(0, MAX_TOPIC);
        }

        return cleaned.isEmpty() ? null : cleaned;
    }
}
