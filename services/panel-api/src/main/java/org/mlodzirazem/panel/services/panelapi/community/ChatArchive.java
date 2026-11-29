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

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.community.TChatBinding;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.community.TChatMessage;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.community.TChatMessageRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The Panel's copy of the messages of a binding. Filled on every live read, by the history import and by the
 * PANEL_NATIVE provider; the community view is always read from here. Rows are upserted by (binding, message name);
 * the author member of a row is only ever set when the Panel itself created the message.
 */
@Component
@RequiredArgsConstructor
@Transactional
public class ChatArchive {
    public static final String ANONYMOUS_LABEL = "—";
    private static final Pattern TRAILING_SIGNATURE = Pattern.compile("\\n*— [^\\n]{1,60}\\s*$");

    /** A thread rebuilt from the archive plus the Panel member who started it (null when unknown or anonymised). */
    public record Archived(ChatThread thread, @Nullable Long authorMemberId) {
    }

    private final TChatMessageRepository messages;
    private final Clock clock;

    public int syncThreads(TChatBinding binding, List<ChatThread> threads) {
        int count = 0;

        for (ChatThread t : threads) {
            upsert(binding, new ChatMessage(t.startMessageId(), t.id(), false, t.text(), t.senderName(), t.createdAt(),
                t.startReactions()), null);
            count++;

            for (ChatReply r : t.replies()) {
                upsert(binding, new ChatMessage(r.id(), t.id(), true, r.text(), r.senderName(), r.createdAt(), r.reactionCount()),
                    null);
                count++;
            }
        }

        return count;
    }

    public TChatMessage upsert(TChatBinding binding, ChatMessage m, @Nullable Long authorMemberId) {
        TChatMessage row = messages.findByBindingIdAndMessageName(binding.getId(), m.name()).orElseGet(TChatMessage::new);
        PostFormat.Decoded post = PostFormat.decode(m.text());
        boolean isNew = row.getId() == null;

        row.setBindingId(binding.getId());
        row.setMessageName(m.name());
        row.setThreadName(m.threadName());
        row.setThreadStart(!m.threadReply());
        row.setText(row.isAnonymized() ? row.getText() : m.text());
        row.setCreatedAt(m.createdAt().atZone(ZoneOffset.UTC));
        row.setPostKind(m.threadReply() ? null : post.kind().name());
        row.setTopic(m.threadReply() ? null : post.topic());
        row.setReactionCount(m.reactionCount());
        row.setSyncedAt(now());
        row.setDeletedAt(null);

        if (!row.isAnonymized()) {
            row.setAuthorLabel(post.authorLabel() != null ? post.authorLabel() : m.senderName());
        }
        if (authorMemberId != null && (isNew || row.getAuthorMemberId() == null)) {
            row.setAuthorMemberId(authorMemberId);
        }

        return messages.save(row);
    }

    /** A message written by the PANEL_NATIVE provider; returns the new thread (or the thread of the reply). */
    public ChatThread appendNative(TChatBinding binding, @Nullable String threadName, String text, long authorMemberId) {
        String thread = threadName != null ? threadName : "native/" + binding.getId() + "/threads/" + UUID.randomUUID();
        String name = "native/" + binding.getId() + "/messages/" + UUID.randomUUID();
        ChatMessage message = new ChatMessage(name, thread, threadName != null, text, null, clock.instant(), 0);
        upsert(binding, message, authorMemberId);

        return threadOf(binding, thread).thread();
    }

    @Transactional(readOnly = true)
    public List<Archived> threads(TChatBinding binding) {
        Map<String, List<TChatMessage>> byThread = new LinkedHashMap<>();

        for (TChatMessage m : messages.findLive(binding.getId())) {
            byThread.computeIfAbsent(m.getThreadName(), k -> new ArrayList<>()).add(m);
        }

        List<Archived> result = new ArrayList<>();

        for (List<TChatMessage> rows : byThread.values()) {
            archived(rows).ifPresent(result::add);
        }

        return result;
    }

    @Transactional(readOnly = true)
    public Archived threadOf(TChatBinding binding, String threadName) {
        return archived(messages.findThread(binding.getId(), threadName).stream().filter(m -> m.getDeletedAt() == null).toList())
            .orElseThrow(() -> new IllegalStateException("thread not archived"));
    }

    @Transactional(readOnly = true)
    public boolean hasThread(TChatBinding binding, String threadName) {
        return messages.findThread(binding.getId(), threadName).stream().anyMatch(m -> m.getDeletedAt() == null && m.isThreadStart());
    }

    /** Removes the author from the messages of an anonymised member: id, label and the signature line of the text. */
    public int anonymizeMember(long memberId) {
        List<TChatMessage> own = messages.findByAuthorMemberId(memberId);

        for (TChatMessage m : own) {
            m.setAuthorMemberId(null);
            m.setAuthorLabel(null);
            m.setAnonymized(true);
            m.setText(TRAILING_SIGNATURE.matcher(m.getText()).replaceFirst(""));
        }

        messages.saveAll(own);

        return own.size();
    }

    private static java.util.Optional<Archived> archived(List<TChatMessage> rows) {
        TChatMessage start = rows.stream().filter(TChatMessage::isThreadStart).findFirst().orElse(null);

        if (start == null) {
            return java.util.Optional.empty();
        }

        List<ChatReply> replies = rows.stream().filter(m -> m != start)
            .map(m -> new ChatReply(m.getMessageName(), m.getText(), m.getAuthorLabel(), m.getCreatedAt().toInstant(),
                m.getReactionCount()))
            .toList();

        ChatThread thread = new ChatThread(start.getThreadName(), start.getMessageName(), start.getText(),
            start.getAuthorLabel(), start.getCreatedAt().toInstant(), start.getReactionCount(), replies);

        return java.util.Optional.of(new Archived(thread, start.getAuthorMemberId()));
    }

    private ZonedDateTime now() {
        return ZonedDateTime.now(clock).withZoneSameInstant(ZoneOffset.UTC);
    }
}
