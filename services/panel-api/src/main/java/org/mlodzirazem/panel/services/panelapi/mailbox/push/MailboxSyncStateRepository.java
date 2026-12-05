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

package org.mlodzirazem.panel.services.panelapi.mailbox.push;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class MailboxSyncStateRepository {
    private static final String COLUMNS =
        "member_id, history_id, watch_expiration, last_notification_at, unread_inbox, updated_at";

    private static final RowMapper<MailboxSyncState> ROW = (rs, rowNum) -> new MailboxSyncState(
        rs.getLong("member_id"),
        rs.getObject("history_id", Long.class),
        instant(rs.getTimestamp("watch_expiration")),
        instant(rs.getTimestamp("last_notification_at")),
        rs.getInt("unread_inbox"),
        rs.getTimestamp("updated_at").toInstant()
    );

    private final JdbcClient jdbc;

    public Optional<MailboxSyncState> find(long memberId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM mailbox_sync_state WHERE member_id = :memberId")
            .param("memberId", memberId)
            .query(ROW)
            .optional();
    }

    public void saveWatch(long memberId, long historyId, Instant expiration) {
        jdbc.sql("""
                INSERT INTO mailbox_sync_state (member_id, history_id, watch_expiration, updated_at)
                VALUES (:memberId, :historyId, :expiration, now())
                ON CONFLICT (member_id) DO UPDATE SET
                    history_id = GREATEST(mailbox_sync_state.history_id, EXCLUDED.history_id),
                    watch_expiration = EXCLUDED.watch_expiration,
                    updated_at = now()
                """)
            .param("memberId", memberId)
            .param("historyId", historyId)
            .param("expiration", Timestamp.from(expiration))
            .update();
    }

    public void saveNotification(long memberId, long historyId, Instant receivedAt, int unreadInbox) {
        jdbc.sql("""
                INSERT INTO mailbox_sync_state (member_id, history_id, last_notification_at, unread_inbox, updated_at)
                VALUES (:memberId, :historyId, :receivedAt, :unreadInbox, now())
                ON CONFLICT (member_id) DO UPDATE SET
                    history_id = GREATEST(mailbox_sync_state.history_id, EXCLUDED.history_id),
                    last_notification_at = EXCLUDED.last_notification_at,
                    unread_inbox = EXCLUDED.unread_inbox,
                    updated_at = now()
                """)
            .param("memberId", memberId)
            .param("historyId", historyId)
            .param("receivedAt", Timestamp.from(receivedAt))
            .param("unreadInbox", unreadInbox)
            .update();
    }

    private static @Nullable Instant instant(@Nullable Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }
}
