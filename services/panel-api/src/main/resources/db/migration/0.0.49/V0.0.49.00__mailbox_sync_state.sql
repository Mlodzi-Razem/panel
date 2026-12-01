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

CREATE TABLE mailbox_sync_state
(
    member_id            BIGINT      NOT NULL PRIMARY KEY REFERENCES members (id) ON DELETE CASCADE,
    history_id           BIGINT,
    watch_expiration     TIMESTAMPTZ,
    last_notification_at TIMESTAMPTZ,
    unread_inbox         INTEGER     NOT NULL DEFAULT 0,
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT mailbox_sync_state_unread_chk CHECK (unread_inbox >= 0)
);
