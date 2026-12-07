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

CREATE SEQUENCE seq_workspace_accounts_id INCREMENT BY 1 CACHE 1;

CREATE TABLE workspace_accounts
(
    id              BIGINT      NOT NULL PRIMARY KEY DEFAULT NEXTVAL('seq_workspace_accounts_id'),
    created_at      timestamptz NOT NULL             DEFAULT CURRENT_TIMESTAMP,
    updated_at      timestamptz NOT NULL             DEFAULT CURRENT_TIMESTAMP,

    member_id       BIGINT      NOT NULL UNIQUE,
    address         TEXT UNIQUE CHECK (address ~ '^[a-z0-9.-]{1,64}@[a-z0-9.-]{1,255}$'),
    google_user_id  TEXT CHECK (google_user_id ~ '^[0-9]{1,32}$'),
    state           TEXT        NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING', 'CREATED', 'ACTIVATED', 'FAILED')),
    attempts        INT         NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at timestamptz NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_error_code TEXT CHECK (last_error_code ~ '^[A-Z0-9_.-]{1,64}$'),
    activated_at    timestamptz,

    CHECK ((state IN ('CREATED', 'ACTIVATED')) = (google_user_id IS NOT NULL)),
    CHECK ((state = 'ACTIVATED') = (activated_at IS NOT NULL))
);

CREATE INDEX workspace_accounts_due_idx ON workspace_accounts (state, next_attempt_at);

CREATE SEQUENCE seq_workspace_activation_tokens_id INCREMENT BY 1 CACHE 1;

CREATE TABLE workspace_activation_tokens
(
    id         BIGINT      NOT NULL PRIMARY KEY DEFAULT NEXTVAL('seq_workspace_activation_tokens_id'),
    created_at timestamptz NOT NULL             DEFAULT CURRENT_TIMESTAMP,
    account_id BIGINT      NOT NULL REFERENCES workspace_accounts (id),
    token_hash CHAR(64)    NOT NULL UNIQUE CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    expires_at timestamptz NOT NULL,
    used_at    timestamptz,
    revoked_at timestamptz,

    CHECK (used_at IS NULL OR revoked_at IS NULL)
);

CREATE INDEX workspace_activation_tokens_account_idx ON workspace_activation_tokens (account_id, id);

CREATE SEQUENCE seq_workspace_account_events_id INCREMENT BY 1 CACHE 1;

CREATE TABLE workspace_account_events
(
    id              BIGINT      NOT NULL PRIMARY KEY DEFAULT NEXTVAL('seq_workspace_account_events_id'),
    occurred_at     timestamptz NOT NULL             DEFAULT CURRENT_TIMESTAMP,
    account_id      BIGINT      NOT NULL REFERENCES workspace_accounts (id),
    kind            TEXT        NOT NULL CHECK (kind IN ('ACCOUNT_CREATED', 'ACCOUNT_ADOPTED', 'CREATE_FAILED', 'LINK_SENT',
                                                         'LINK_NOT_SENT', 'LINK_REISSUED', 'ACTIVATED')),
    actor_member_id BIGINT,
    fields          TEXT[]      NOT NULL             DEFAULT '{}'
);

CREATE INDEX workspace_account_events_account_idx ON workspace_account_events (account_id, id);

CREATE FUNCTION workspace_account_events_append_only() RETURNS trigger AS
$$
BEGIN
    RAISE EXCEPTION 'workspace_account_events is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER workspace_account_events_no_update
    BEFORE UPDATE OR DELETE
    ON workspace_account_events
    FOR EACH ROW
EXECUTE FUNCTION workspace_account_events_append_only();
