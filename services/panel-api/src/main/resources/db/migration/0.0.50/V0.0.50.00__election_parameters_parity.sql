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

ALTER TABLE elections
    ADD COLUMN target_body_id       BIGINT REFERENCES bodies (id),
    ADD COLUMN seats_to_fill        INTEGER,
    ADD COLUMN seats_full           INTEGER,
    ADD COLUMN roll_date            DATE,
    ADD COLUMN blank_vote           BOOLEAN,
    ADD COLUMN tie_rule             TEXT,
    ADD COLUMN min_turnout_percent  INTEGER,
    ADD COLUMN parameters_set_at    TIMESTAMPTZ;

ALTER TABLE elections
    ADD CONSTRAINT elections_parameters_chk CHECK (
        (target_body_id IS NULL AND seats_to_fill IS NULL AND seats_full IS NULL AND roll_date IS NULL
            AND blank_vote IS NULL AND tie_rule IS NULL AND min_turnout_percent IS NULL
            AND parameters_set_at IS NULL)
        OR (target_body_id IS NOT NULL AND seats_to_fill IS NOT NULL AND seats_full IS NOT NULL
            AND roll_date IS NOT NULL AND blank_vote IS NOT NULL AND tie_rule IS NOT NULL
            AND parameters_set_at IS NOT NULL)),
    ADD CONSTRAINT elections_seats_chk CHECK (seats_to_fill IS NULL
        OR (seats_full >= 1 AND seats_to_fill >= 1 AND seats_to_fill <= seats_full)),
    ADD CONSTRAINT elections_tie_rule_chk CHECK (tie_rule IS NULL OR tie_rule IN ('KKW_DECISION')),
    ADD CONSTRAINT elections_turnout_chk CHECK (min_turnout_percent IS NULL
        OR (min_turnout_percent >= 1 AND min_turnout_percent <= 100));

ALTER TABLE elections DROP CONSTRAINT elections_threshold_chk;
ALTER TABLE elections ADD CONSTRAINT elections_threshold_chk CHECK (trustee_threshold >= 2);

CREATE SEQUENCE seq_election_parameter_revisions_id;

CREATE TABLE election_parameter_revisions
(
    id                   BIGINT      NOT NULL DEFAULT nextval('seq_election_parameter_revisions_id') PRIMARY KEY,
    election_id          BIGINT      NOT NULL REFERENCES elections (id),
    target_body_id       BIGINT      NOT NULL REFERENCES bodies (id),
    seats_to_fill        INTEGER     NOT NULL,
    seats_full           INTEGER     NOT NULL,
    roll_date            DATE        NOT NULL,
    blank_vote           BOOLEAN     NOT NULL,
    tie_rule             TEXT        NOT NULL,
    min_turnout_percent  INTEGER,
    decision_reference   TEXT        NOT NULL,
    reason               TEXT,
    set_by_id            BIGINT REFERENCES members (id),
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT election_parameter_revisions_reference_chk CHECK (btrim(decision_reference) <> ''
        AND char_length(decision_reference) <= 200),
    CONSTRAINT election_parameter_revisions_reason_chk CHECK (reason IS NULL OR char_length(reason) <= 500)
);

CREATE INDEX election_parameter_revisions_election_idx ON election_parameter_revisions (election_id, id);

CREATE TRIGGER election_parameter_revisions_append_only_trg BEFORE UPDATE OR DELETE ON election_parameter_revisions
    FOR EACH ROW EXECUTE FUNCTION election_history_append_only();

ALTER TABLE election_candidacies
    ADD COLUMN parity_group TEXT,
    ADD CONSTRAINT election_candidacies_parity_chk CHECK (parity_group IS NULL
        OR parity_group IN ('FEMALE', 'NON_FEMALE'));

CREATE OR REPLACE FUNCTION election_candidacies_guard() RETURNS trigger AS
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
        OR NEW.warnings IS DISTINCT FROM OLD.warnings
        OR NEW.parity_group IS DISTINCT FROM OLD.parity_group THEN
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

CREATE SEQUENCE seq_mandate_parity_declarations_id;

CREATE TABLE mandate_parity_declarations
(
    id                 BIGINT      NOT NULL DEFAULT nextval('seq_mandate_parity_declarations_id') PRIMARY KEY,
    body_membership_id BIGINT      NOT NULL REFERENCES body_memberships (id),
    parity_group       TEXT        NOT NULL,
    source             TEXT        NOT NULL,
    candidacy_id       BIGINT REFERENCES election_candidacies (id),
    decision_reference TEXT,
    reason             TEXT,
    declared_by_id     BIGINT REFERENCES members (id),
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT mandate_parity_declarations_group_chk CHECK (parity_group IN ('FEMALE', 'NON_FEMALE')),
    CONSTRAINT mandate_parity_declarations_source_chk CHECK (source IN ('CANDIDACY', 'KKW_ENTRY')),
    CONSTRAINT mandate_parity_declarations_source_fields_chk CHECK (
        (source = 'CANDIDACY' AND candidacy_id IS NOT NULL)
        OR (source = 'KKW_ENTRY' AND candidacy_id IS NULL AND decision_reference IS NOT NULL
            AND btrim(decision_reference) <> '')),
    CONSTRAINT mandate_parity_declarations_lengths_chk CHECK (
        (decision_reference IS NULL OR char_length(decision_reference) <= 200)
        AND (reason IS NULL OR char_length(reason) <= 500))
);

CREATE INDEX mandate_parity_declarations_membership_idx ON mandate_parity_declarations (body_membership_id, id);
CREATE UNIQUE INDEX mandate_parity_declarations_candidacy_uq ON mandate_parity_declarations (candidacy_id)
    WHERE candidacy_id IS NOT NULL;

CREATE TRIGGER mandate_parity_declarations_append_only_trg BEFORE UPDATE OR DELETE ON mandate_parity_declarations
    FOR EACH ROW EXECUTE FUNCTION election_history_append_only();

CREATE SEQUENCE seq_election_tie_resolutions_id;

CREATE TABLE election_tie_resolutions
(
    id                    BIGINT      NOT NULL DEFAULT nextval('seq_election_tie_resolutions_id') PRIMARY KEY,
    election_id           BIGINT      NOT NULL REFERENCES elections (id),
    ordered_candidacy_ids BIGINT[]    NOT NULL,
    decision_reference    TEXT        NOT NULL,
    reason                TEXT        NOT NULL,
    resolved_by_id        BIGINT REFERENCES members (id),
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT election_tie_resolutions_election_uq UNIQUE (election_id),
    CONSTRAINT election_tie_resolutions_reference_chk CHECK (btrim(decision_reference) <> ''
        AND char_length(decision_reference) <= 200),
    CONSTRAINT election_tie_resolutions_reason_chk CHECK (btrim(reason) <> '' AND char_length(reason) <= 500),
    CONSTRAINT election_tie_resolutions_ids_chk CHECK (cardinality(ordered_candidacy_ids) >= 2)
);

CREATE TRIGGER election_tie_resolutions_append_only_trg BEFORE UPDATE OR DELETE ON election_tie_resolutions
    FOR EACH ROW EXECUTE FUNCTION election_history_append_only();

CREATE SEQUENCE seq_election_results_id;

CREATE TABLE election_results
(
    id                          BIGINT      NOT NULL DEFAULT nextval('seq_election_results_id') PRIMARY KEY,
    election_id                 BIGINT      NOT NULL REFERENCES elections (id),
    question_id                 BIGINT      NOT NULL,
    seats_to_fill               INTEGER     NOT NULL,
    seats_full                  INTEGER     NOT NULL,
    parity_cap                  INTEGER     NOT NULL,
    unfilled                    INTEGER     NOT NULL,
    blank_votes                 INTEGER,
    voted_count                 INTEGER,
    roll_size                   INTEGER,
    quorum_met                  BOOLEAN     NOT NULL DEFAULT TRUE,
    computed_by_id              BIGINT REFERENCES members (id),
    computed_at                 TIMESTAMPTZ NOT NULL DEFAULT now(),
    approved_at                 TIMESTAMPTZ,
    approved_by_id              BIGINT REFERENCES members (id),
    approval_decision_reference TEXT,
    term_start                  DATE,
    CONSTRAINT election_results_election_uq UNIQUE (election_id),
    CONSTRAINT election_results_question_fk FOREIGN KEY (election_id, question_id)
        REFERENCES election_questions (election_id, id),
    CONSTRAINT election_results_unfilled_chk CHECK (unfilled >= 0 AND unfilled <= seats_to_fill),
    CONSTRAINT election_results_approval_chk CHECK (
        (approved_at IS NULL AND approved_by_id IS NULL AND approval_decision_reference IS NULL AND term_start IS NULL)
        OR (approved_at IS NOT NULL AND approved_by_id IS NOT NULL AND approval_decision_reference IS NOT NULL
            AND btrim(approval_decision_reference) <> '' AND term_start IS NOT NULL
            AND char_length(approval_decision_reference) <= 200))
);

CREATE FUNCTION election_results_guard() RETURNS trigger AS
$$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'election results are never deleted' USING ERRCODE = '23514';
    END IF;

    IF OLD.approved_at IS NOT NULL THEN
        RAISE EXCEPTION 'an approved election result is immutable' USING ERRCODE = '23514';
    END IF;

    IF NEW.election_id <> OLD.election_id
        OR NEW.question_id <> OLD.question_id
        OR NEW.seats_to_fill <> OLD.seats_to_fill
        OR NEW.seats_full <> OLD.seats_full
        OR NEW.parity_cap <> OLD.parity_cap
        OR NEW.unfilled <> OLD.unfilled
        OR NEW.blank_votes IS DISTINCT FROM OLD.blank_votes
        OR NEW.voted_count IS DISTINCT FROM OLD.voted_count
        OR NEW.roll_size IS DISTINCT FROM OLD.roll_size
        OR NEW.quorum_met <> OLD.quorum_met
        OR NEW.computed_at <> OLD.computed_at THEN
        RAISE EXCEPTION 'the computed election result cannot be rewritten' USING ERRCODE = '23514';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER election_results_guard_trg BEFORE UPDATE OR DELETE ON election_results
    FOR EACH ROW EXECUTE FUNCTION election_results_guard();

CREATE SEQUENCE seq_election_result_entries_id;

CREATE TABLE election_result_entries
(
    id           BIGINT  NOT NULL DEFAULT nextval('seq_election_result_entries_id') PRIMARY KEY,
    result_id    BIGINT  NOT NULL REFERENCES election_results (id),
    candidacy_id BIGINT  NOT NULL REFERENCES election_candidacies (id),
    votes        INTEGER NOT NULL,
    parity_group TEXT    NOT NULL,
    outcome      TEXT    NOT NULL,
    CONSTRAINT election_result_entries_votes_chk CHECK (votes >= 0),
    CONSTRAINT election_result_entries_group_chk CHECK (parity_group IN ('FEMALE', 'NON_FEMALE')),
    CONSTRAINT election_result_entries_outcome_chk CHECK (outcome IN ('ELECTED', 'SKIPPED_PARITY', 'NOT_ELECTED')),
    CONSTRAINT election_result_entries_uq UNIQUE (result_id, candidacy_id)
);

CREATE TRIGGER election_result_entries_append_only_trg BEFORE UPDATE OR DELETE ON election_result_entries
    FOR EACH ROW EXECUTE FUNCTION election_history_append_only();
