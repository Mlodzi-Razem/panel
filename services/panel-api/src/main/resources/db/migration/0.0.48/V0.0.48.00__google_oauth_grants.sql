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

CREATE TABLE google_oauth_grants
(
    member_id         BIGINT      NOT NULL PRIMARY KEY REFERENCES members (id) ON DELETE CASCADE,
    google_subject    TEXT        NOT NULL,
    google_email      TEXT        NOT NULL,
    scopes            TEXT[]      NOT NULL DEFAULT '{}',
    refresh_token_enc BYTEA,
    token_nonce       BYTEA,
    key_version       INTEGER     NOT NULL DEFAULT 1,
    status            TEXT        NOT NULL DEFAULT 'CONNECTED',
    granted_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_used_at      TIMESTAMPTZ,
    revoked_at        TIMESTAMPTZ,
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT google_oauth_grants_status_chk CHECK (status IN ('CONNECTED', 'REAUTH_REQUIRED', 'REVOKED')),
    CONSTRAINT google_oauth_grants_token_chk CHECK (
        (status = 'CONNECTED') = (refresh_token_enc IS NOT NULL AND token_nonce IS NOT NULL)
        OR status = 'REAUTH_REQUIRED')
);

CREATE INDEX google_oauth_grants_status_idx ON google_oauth_grants (status);
