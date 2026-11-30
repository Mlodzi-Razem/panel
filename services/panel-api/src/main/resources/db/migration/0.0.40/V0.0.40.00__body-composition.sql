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

-- Package B: editing the composition of an organ by the people who sit in it, and what follows from a change.
--
-- body_function_grants (0.0.39): the permission matrix; this migration only seeds BODY_COMPOSITION_MANAGE into it.
-- body_linked_resources: what an organ owns beside its main group address (bodies.email): further Google groups,
--   shared mailboxes (= Google groups) and Drive folders. Managed by ORGANS_ADMIN. Chat spaces stay in
--   chat_channel_bindings (owner BODY) and are only displayed next to these.
-- body_sync_status: the outcome of the last synchronisation of one organ with Google (one row per organ, overwritten:
--   it is operational state, the mandates stay the source of truth and the history).

-- body_function_grants itself is created and filled by 0.0.39 (the permission matrix); only the seed is here.

-- Seed (owner's decision to be revisited in the matrix): the ZO coordinator edits the composition of the own ZO,
-- every function of the ZK edits the composition of any organ.
INSERT INTO body_function_grants (member_type_id, permission_type, scope)
SELECT mt.id, 'BODY_COMPOSITION_MANAGE', 'BODY'
FROM body_template_member_types mt
         JOIN body_templates t ON t.id = mt.body_template_id
WHERE t.kind = 'DISTRICT_BOARD'
  AND mt.code = 'COORDINATOR'
ON CONFLICT DO NOTHING;

INSERT INTO body_function_grants (member_type_id, permission_type, scope)
SELECT mt.id, 'BODY_COMPOSITION_MANAGE', 'GLOBAL'
FROM body_template_member_types mt
         JOIN body_templates t ON t.id = mt.body_template_id
WHERE t.kind = 'NATIONAL_BOARD'
ON CONFLICT DO NOTHING;

CREATE SEQUENCE seq_body_linked_resources_id;

CREATE TABLE body_linked_resources
(
    id            BIGINT      NOT NULL DEFAULT nextval('seq_body_linked_resources_id') PRIMARY KEY,
    body_id       BIGINT      NOT NULL REFERENCES bodies (id) ON DELETE CASCADE,
    kind          TEXT        NOT NULL,
    address       TEXT        NOT NULL,
    label         TEXT,
    created_by_id BIGINT REFERENCES members (id),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT body_linked_resources_kind_chk CHECK (kind IN ('GOOGLE_GROUP', 'SHARED_MAILBOX', 'DRIVE_FOLDER')),
    CONSTRAINT body_linked_resources_address_chk CHECK (btrim(address) <> '' AND char_length(address) <= 300),
    CONSTRAINT body_linked_resources_label_chk CHECK (label IS NULL OR char_length(label) <= 120)
);

CREATE UNIQUE INDEX body_linked_resources_uq ON body_linked_resources (body_id, kind, lower(address));

CREATE TABLE body_sync_status
(
    body_id          BIGINT      NOT NULL PRIMARY KEY REFERENCES bodies (id) ON DELETE CASCADE,
    state            TEXT        NOT NULL,
    error_code       TEXT,
    attempts         INTEGER     NOT NULL DEFAULT 0,
    pending_since    TIMESTAMPTZ,
    last_attempt_at  TIMESTAMPTZ,
    last_success_at  TIMESTAMPTZ,
    next_attempt_at  TIMESTAMPTZ,
    planned_changes  INTEGER,
    applied_changes  INTEGER,
    CONSTRAINT body_sync_status_state_chk CHECK (state IN ('OK', 'PENDING', 'ERROR', 'DISABLED', 'DRY_RUN', 'NO_GROUPS'))
);

CREATE INDEX body_sync_status_retry_idx ON body_sync_status (next_attempt_at) WHERE next_attempt_at IS NOT NULL;
