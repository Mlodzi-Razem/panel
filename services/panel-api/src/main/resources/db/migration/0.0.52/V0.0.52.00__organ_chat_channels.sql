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

ALTER TABLE chat_channel_bindings
    DROP CONSTRAINT chat_bindings_purpose_chk,
    ADD CONSTRAINT chat_bindings_purpose_chk CHECK (purpose IN ('GENERAL', 'ANNOUNCEMENTS', 'CHANNEL'));

DROP INDEX chat_bindings_owner_uq;

CREATE UNIQUE INDEX chat_bindings_owner_uq ON chat_channel_bindings (owner_kind, owner_ref, purpose)
    WHERE state <> 'ARCHIVED' AND purpose <> 'CHANNEL';

CREATE UNIQUE INDEX chat_bindings_channel_uq ON chat_channel_bindings (space_name)
    WHERE state <> 'ARCHIVED' AND purpose = 'CHANNEL';
