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

ALTER TYPE permission_type ADD VALUE IF NOT EXISTS 'ELECTIONS_READ';
ALTER TYPE permission_type ADD VALUE IF NOT EXISTS 'ELECTIONS_MANAGE';
ALTER TYPE permission_type ADD VALUE IF NOT EXISTS 'ELECTIONS_TRUSTEE';

INSERT INTO body_template_incompatibilities (body_template_id, other_body_template_id, single_member_exempt_template_id)
SELECT LEAST(a.id, b.id), GREATEST(a.id, b.id), NULL
FROM body_templates a
         JOIN body_templates b ON b.kind = 'ELECTORAL_COMMISSION'
WHERE a.kind = 'NATIONAL_IT_PROXY'
ON CONFLICT DO NOTHING;

CREATE SEQUENCE seq_elections_id;

CREATE TABLE elections
(
    id                       BIGINT      NOT NULL DEFAULT nextval('seq_elections_id') PRIMARY KEY,
    title                    TEXT        NOT NULL,
    kind                     TEXT        NOT NULL,
    district_body_id         BIGINT REFERENCES bodies (id),
    kkw_body_id              BIGINT      NOT NULL REFERENCES bodies (id),
    decision_reference       TEXT        NOT NULL,
    state                    TEXT        NOT NULL DEFAULT 'DRAFT',
    nominations_open_at      TIMESTAMPTZ,
    nominations_close_at     TIMESTAMPTZ,
    verification_deadline_at TIMESTAMPTZ,
    voting_open_at           TIMESTAMPTZ,
    voting_close_at          TIMESTAMPTZ,
    results_announcement_at  TIMESTAMPTZ,
    trustee_threshold        INTEGER     NOT NULL DEFAULT 2,
    belenios_uuid            TEXT,
    election_fingerprint     TEXT,
    created_by_id            BIGINT REFERENCES members (id),
    created_at               TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at               TIMESTAMPTZ,
    CONSTRAINT elections_title_chk CHECK (btrim(title) <> '' AND char_length(title) <= 200),
    CONSTRAINT elections_kind_chk CHECK (kind IN ('GENERAL_ASSEMBLY', 'DISTRICT_ASSEMBLY', 'SUPPLEMENTARY', 'BODY')),
    CONSTRAINT elections_district_chk CHECK ((kind = 'DISTRICT_ASSEMBLY') = (district_body_id IS NOT NULL)),
    CONSTRAINT elections_state_chk CHECK (state IN ('DRAFT', 'NOMINATIONS_OPEN', 'VERIFICATION', 'READY', 'VOTING',
                                                    'VOTING_CLOSED', 'RESULT_PUBLISHED', 'CANCELLED')),
    CONSTRAINT elections_decision_reference_chk CHECK (btrim(decision_reference) <> ''
        AND char_length(decision_reference) <= 200),
    CONSTRAINT elections_threshold_chk CHECK (trustee_threshold = 2),
    CONSTRAINT elections_schedule_chk CHECK (
        (nominations_open_at IS NULL OR nominations_close_at IS NULL OR nominations_open_at < nominations_close_at)
        AND (nominations_close_at IS NULL OR verification_deadline_at IS NULL
            OR nominations_close_at <= verification_deadline_at)
        AND (verification_deadline_at IS NULL OR voting_open_at IS NULL
            OR verification_deadline_at <= voting_open_at)
        AND (voting_open_at IS NULL OR voting_close_at IS NULL OR voting_open_at < voting_close_at)
        AND (voting_close_at IS NULL OR results_announcement_at IS NULL
            OR voting_close_at <= results_announcement_at)),
    CONSTRAINT elections_belenios_uuid_uq UNIQUE (belenios_uuid)
);

CREATE INDEX elections_state_idx ON elections (state);

CREATE SEQUENCE seq_election_events_id;

CREATE TABLE election_events
(
    id                 BIGINT      NOT NULL DEFAULT nextval('seq_election_events_id') PRIMARY KEY,
    election_id        BIGINT      NOT NULL REFERENCES elections (id),
    event_type         TEXT        NOT NULL,
    actor_member_id    BIGINT REFERENCES members (id),
    payload            JSONB       NOT NULL DEFAULT '{}'::jsonb,
    reason             TEXT,
    decision_reference TEXT,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT election_events_type_chk CHECK (btrim(event_type) <> '' AND char_length(event_type) <= 60),
    CONSTRAINT election_events_reason_chk CHECK (reason IS NULL OR char_length(reason) <= 500),
    CONSTRAINT election_events_reference_chk CHECK (decision_reference IS NULL OR char_length(decision_reference) <= 200)
);

CREATE INDEX election_events_election_idx ON election_events (election_id, id);

CREATE FUNCTION election_history_append_only() RETURNS trigger AS
$$
BEGIN
    RAISE EXCEPTION '% is append-only: % is not allowed', TG_TABLE_NAME, TG_OP USING ERRCODE = '23514';
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER election_events_append_only_trg BEFORE UPDATE OR DELETE ON election_events
    FOR EACH ROW EXECUTE FUNCTION election_history_append_only();

CREATE SEQUENCE seq_election_questions_id;

CREATE TABLE election_questions
(
    id             BIGINT  NOT NULL DEFAULT nextval('seq_election_questions_id') PRIMARY KEY,
    election_id    BIGINT  NOT NULL REFERENCES elections (id),
    ordinal        INTEGER NOT NULL,
    title          TEXT    NOT NULL,
    body_id        BIGINT REFERENCES bodies (id),
    member_type_id BIGINT REFERENCES body_template_member_types (id),
    seats          INTEGER NOT NULL,
    min_choices    INTEGER NOT NULL DEFAULT 0,
    max_choices    INTEGER NOT NULL,
    CONSTRAINT election_questions_title_chk CHECK (btrim(title) <> '' AND char_length(title) <= 200),
    CONSTRAINT election_questions_seats_chk CHECK (seats >= 1 AND seats <= 1000),
    CONSTRAINT election_questions_choices_chk CHECK (min_choices >= 0 AND max_choices >= 1 AND min_choices <= max_choices),
    CONSTRAINT election_questions_function_chk CHECK (member_type_id IS NULL OR body_id IS NOT NULL),
    CONSTRAINT election_questions_ordinal_uq UNIQUE (election_id, ordinal),
    CONSTRAINT election_questions_election_id_uq UNIQUE (election_id, id)
);

CREATE FUNCTION election_questions_guard() RETURNS trigger AS
$$
DECLARE
    target BIGINT;
    current_state TEXT;
BEGIN
    IF TG_OP = 'DELETE' THEN
        target := OLD.election_id;
    ELSE
        target := NEW.election_id;
    END IF;

    SELECT state INTO current_state FROM elections WHERE id = target;

    IF current_state IS DISTINCT FROM 'DRAFT' THEN
        RAISE EXCEPTION 'the questions of an election are fixed once it leaves DRAFT' USING ERRCODE = '23514';
    END IF;

    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER election_questions_guard_trg BEFORE INSERT OR UPDATE OR DELETE ON election_questions
    FOR EACH ROW EXECUTE FUNCTION election_questions_guard();

CREATE SEQUENCE seq_election_candidacies_id;

CREATE TABLE election_candidacies
(
    id                                BIGINT      NOT NULL DEFAULT nextval('seq_election_candidacies_id') PRIMARY KEY,
    election_id                       BIGINT      NOT NULL REFERENCES elections (id),
    question_id                       BIGINT      NOT NULL,
    candidate_member_id               BIGINT      NOT NULL REFERENCES members (id),
    submitted_by_member_id            BIGINT      NOT NULL REFERENCES members (id),
    submitted_at                      TIMESTAMPTZ NOT NULL DEFAULT now(),
    consent_at                        TIMESTAMPTZ,
    warnings                          JSONB       NOT NULL DEFAULT '[]'::jsonb,
    verification_decision             TEXT,
    verification_decided_at           TIMESTAMPTZ,
    verification_decided_by_member_id BIGINT REFERENCES members (id),
    verification_decision_reference   TEXT,
    verification_reason               TEXT,
    CONSTRAINT election_candidacies_question_fk FOREIGN KEY (election_id, question_id)
        REFERENCES election_questions (election_id, id),
    CONSTRAINT election_candidacies_candidate_uq UNIQUE (question_id, candidate_member_id),
    CONSTRAINT election_candidacies_decision_chk CHECK (verification_decision IS NULL
        OR verification_decision IN ('ACCEPTED', 'REJECTED')),
    CONSTRAINT election_candidacies_decision_fields_chk CHECK (
        (verification_decision IS NULL AND verification_decided_at IS NULL
            AND verification_decided_by_member_id IS NULL AND verification_decision_reference IS NULL
            AND verification_reason IS NULL)
        OR (verification_decision IS NOT NULL AND verification_decided_at IS NOT NULL
            AND verification_decided_by_member_id IS NOT NULL AND verification_decision_reference IS NOT NULL
            AND btrim(verification_decision_reference) <> '')),
    CONSTRAINT election_candidacies_accepted_consent_chk CHECK (
        verification_decision IS DISTINCT FROM 'ACCEPTED' OR consent_at IS NOT NULL),
    CONSTRAINT election_candidacies_lengths_chk CHECK (
        (verification_decision_reference IS NULL OR char_length(verification_decision_reference) <= 200)
        AND (verification_reason IS NULL OR char_length(verification_reason) <= 500))
);

CREATE INDEX election_candidacies_election_idx ON election_candidacies (election_id, question_id);
CREATE INDEX election_candidacies_candidate_idx ON election_candidacies (candidate_member_id);

CREATE FUNCTION election_candidacies_guard() RETURNS trigger AS
$$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'candidacies are never deleted' USING ERRCODE = '23514';
    END IF;

    IF NEW.election_id <> OLD.election_id
        OR NEW.question_id <> OLD.question_id
        OR NEW.candidate_member_id <> OLD.candidate_member_id
        OR NEW.submitted_by_member_id <> OLD.submitted_by_member_id
        OR NEW.submitted_at <> OLD.submitted_at
        OR NEW.warnings IS DISTINCT FROM OLD.warnings THEN
        RAISE EXCEPTION 'a candidacy cannot be rewritten' USING ERRCODE = '23514';
    END IF;

    IF OLD.consent_at IS NOT NULL AND NEW.consent_at IS DISTINCT FROM OLD.consent_at THEN
        RAISE EXCEPTION 'the consent of a candidate is recorded once' USING ERRCODE = '23514';
    END IF;

    IF OLD.verification_decision IS NOT NULL AND (
        NEW.verification_decision IS DISTINCT FROM OLD.verification_decision
            OR NEW.verification_decided_at IS DISTINCT FROM OLD.verification_decided_at
            OR NEW.verification_decided_by_member_id IS DISTINCT FROM OLD.verification_decided_by_member_id
            OR NEW.verification_decision_reference IS DISTINCT FROM OLD.verification_decision_reference
            OR NEW.verification_reason IS DISTINCT FROM OLD.verification_reason) THEN
        RAISE EXCEPTION 'the verification decision of the commission is immutable' USING ERRCODE = '23514';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER election_candidacies_guard_trg BEFORE UPDATE OR DELETE ON election_candidacies
    FOR EACH ROW EXECUTE FUNCTION election_candidacies_guard();

CREATE SEQUENCE seq_election_trustees_id;

CREATE TABLE election_trustees
(
    id            BIGINT      NOT NULL DEFAULT nextval('seq_election_trustees_id') PRIMARY KEY,
    election_id   BIGINT      NOT NULL REFERENCES elections (id),
    member_id     BIGINT      NOT NULL REFERENCES members (id),
    role          TEXT        NOT NULL,
    created_by_id BIGINT REFERENCES members (id),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT election_trustees_role_chk CHECK (role IN ('TRUSTEE', 'CREDENTIAL_AUTHORITY')),
    CONSTRAINT election_trustees_uq UNIQUE (election_id, member_id, role)
);

CREATE FUNCTION election_trustees_guard() RETURNS trigger AS
$$
DECLARE
    target BIGINT;
    current_state TEXT;
BEGIN
    IF TG_OP = 'DELETE' THEN
        target := OLD.election_id;
    ELSE
        target := NEW.election_id;
    END IF;

    SELECT state INTO current_state FROM elections WHERE id = target;

    IF current_state IS NULL OR current_state NOT IN ('DRAFT', 'NOMINATIONS_OPEN', 'VERIFICATION') THEN
        RAISE EXCEPTION 'the trustees of an election are fixed once it is READY' USING ERRCODE = '23514';
    END IF;

    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER election_trustees_guard_trg BEFORE INSERT OR UPDATE OR DELETE ON election_trustees
    FOR EACH ROW EXECUTE FUNCTION election_trustees_guard();

CREATE SEQUENCE seq_election_roll_snapshots_id;

CREATE TABLE election_roll_snapshots
(
    id                 BIGINT      NOT NULL DEFAULT nextval('seq_election_roll_snapshots_id') PRIMARY KEY,
    election_id        BIGINT      NOT NULL REFERENCES elections (id),
    policy_code        TEXT        NOT NULL,
    decision_reference TEXT        NOT NULL,
    entries_count      INTEGER     NOT NULL,
    frozen_by_id       BIGINT REFERENCES members (id),
    frozen_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT election_roll_snapshots_election_uq UNIQUE (election_id),
    CONSTRAINT election_roll_snapshots_count_chk CHECK (entries_count >= 0),
    CONSTRAINT election_roll_snapshots_reference_chk CHECK (btrim(decision_reference) <> ''
        AND char_length(decision_reference) <= 200)
);

CREATE TRIGGER election_roll_snapshots_append_only_trg BEFORE UPDATE OR DELETE ON election_roll_snapshots
    FOR EACH ROW EXECUTE FUNCTION election_history_append_only();

CREATE SEQUENCE seq_election_roll_entries_id;

CREATE TABLE election_roll_entries
(
    id          BIGINT NOT NULL DEFAULT nextval('seq_election_roll_entries_id') PRIMARY KEY,
    snapshot_id BIGINT NOT NULL REFERENCES election_roll_snapshots (id),
    member_id   BIGINT NOT NULL REFERENCES members (id),
    login       TEXT   NOT NULL,
    district_id BIGINT REFERENCES bodies (id),
    CONSTRAINT election_roll_entries_login_chk CHECK (btrim(login) <> '' AND login = lower(login)
        AND position('@' IN login) > 1),
    CONSTRAINT election_roll_entries_member_uq UNIQUE (snapshot_id, member_id),
    CONSTRAINT election_roll_entries_login_uq UNIQUE (snapshot_id, login)
);

CREATE TRIGGER election_roll_entries_append_only_trg BEFORE UPDATE OR DELETE ON election_roll_entries
    FOR EACH ROW EXECUTE FUNCTION election_history_append_only();
