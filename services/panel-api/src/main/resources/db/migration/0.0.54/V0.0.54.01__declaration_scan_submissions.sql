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

CREATE TYPE declaration_scan_status AS ENUM ('PENDING', 'ACCEPTED', 'REJECTED');

CREATE SEQUENCE seq_declaration_scan_submissions_id INCREMENT BY 1 CACHE 1;

CREATE TABLE declaration_scan_submissions
(
    id                 BIGINT      NOT NULL PRIMARY KEY DEFAULT NEXTVAL('seq_declaration_scan_submissions_id'),
    created_at         timestamptz NOT NULL             DEFAULT CURRENT_TIMESTAMP,
    updated_at         timestamptz,
    created_by_user_id BIGINT REFERENCES members (id),
    updated_by_user_id BIGINT REFERENCES members (id),

    case_id            BIGINT      NOT NULL REFERENCES recruitment_cases (id),
    session_id         BIGINT      NOT NULL REFERENCES declaration_form_sessions (id),
    artifact_id        BIGINT      NOT NULL UNIQUE REFERENCES declaration_artifacts (id),
    media_type         TEXT        NOT NULL CHECK (media_type IN ('application/pdf', 'image/jpeg', 'image/png')),
    status             declaration_scan_status NOT NULL DEFAULT 'PENDING',
    decided_at         timestamptz,
    decided_by         BIGINT REFERENCES members (id),
    rejection_reason   TEXT,

    CHECK ((status = 'PENDING') = (decided_at IS NULL)),
    CHECK ((status = 'PENDING') = (decided_by IS NULL)),
    CHECK (rejection_reason IS NULL OR status = 'REJECTED')
);

CREATE UNIQUE INDEX declaration_scan_submissions_pending_idx
    ON declaration_scan_submissions (case_id)
    WHERE status = 'PENDING';

CREATE INDEX declaration_scan_submissions_case_idx ON declaration_scan_submissions (case_id);
