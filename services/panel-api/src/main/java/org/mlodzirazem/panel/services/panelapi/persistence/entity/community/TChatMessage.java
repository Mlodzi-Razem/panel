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

package org.mlodzirazem.panel.services.panelapi.persistence.entity.community;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

import java.time.ZonedDateTime;

@Getter
@Setter
@Entity
@Table(name = "chat_messages_archive")
@SequenceGenerator(name = "seq_chat_messages_archive_id", sequenceName = "seq_chat_messages_archive_id", allocationSize = 1)
public class TChatMessage {
    @Id
    @GeneratedValue(generator = "seq_chat_messages_archive_id", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "binding_id", nullable = false)
    private long bindingId;

    @Column(name = "message_name", nullable = false)
    private String messageName;

    @Column(name = "thread_name", nullable = false)
    private String threadName;

    @Column(name = "thread_start", nullable = false)
    private boolean threadStart;

    @Column(name = "author_member_id")
    private @Nullable Long authorMemberId;

    @Column(name = "author_label")
    private @Nullable String authorLabel;

    @Column(name = "anonymized", nullable = false)
    private boolean anonymized;

    @Column(name = "created_at", nullable = false)
    private ZonedDateTime createdAt;

    @Column(name = "text", nullable = false)
    private String text;

    @Column(name = "post_kind")
    private @Nullable String postKind;

    @Column(name = "topic")
    private @Nullable String topic;

    @Column(name = "reaction_count", nullable = false)
    private int reactionCount;

    @Column(name = "synced_at", nullable = false)
    private ZonedDateTime syncedAt;

    @Column(name = "attachments", nullable = false)
    private String attachments = "[]";

    @Column(name = "reactions", nullable = false)
    private String reactions = "[]";

    @Column(name = "deleted_at")
    private @Nullable ZonedDateTime deletedAt;
}
