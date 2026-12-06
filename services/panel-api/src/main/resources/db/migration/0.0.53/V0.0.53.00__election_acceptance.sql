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
    ADD COLUMN ballot_mode TEXT,
    ADD CONSTRAINT elections_ballot_mode_chk CHECK (ballot_mode IS NULL OR ballot_mode IN ('PLURALITY', 'ACCEPTANCE'));

ALTER TABLE election_results
    ADD COLUMN ballot_mode TEXT,
    ADD CONSTRAINT election_results_ballot_mode_chk CHECK (ballot_mode IS NULL
        OR ballot_mode IN ('PLURALITY', 'ACCEPTANCE'));

CREATE OR REPLACE FUNCTION election_results_guard() RETURNS trigger AS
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
        OR NEW.ballot_mode IS DISTINCT FROM OLD.ballot_mode
        OR NEW.computed_at <> OLD.computed_at THEN
        RAISE EXCEPTION 'the computed election result cannot be rewritten' USING ERRCODE = '23514';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

ALTER TABLE election_result_entries
    ADD COLUMN votes_for     INTEGER,
    ADD COLUMN votes_against INTEGER,
    ADD COLUMN votes_abstain INTEGER,
    DROP CONSTRAINT election_result_entries_outcome_chk,
    ADD CONSTRAINT election_result_entries_outcome_chk CHECK (
        outcome IN ('ELECTED', 'SKIPPED_PARITY', 'NOT_ELECTED', 'REJECTED_BY_VOTERS')),
    ADD CONSTRAINT election_result_entries_acceptance_chk CHECK (
        (votes_for IS NULL AND votes_against IS NULL AND votes_abstain IS NULL)
        OR (votes_for >= 0 AND votes_against >= 0 AND votes_abstain >= 0)),
    ADD CONSTRAINT election_result_entries_rejected_chk CHECK (
        outcome <> 'REJECTED_BY_VOTERS' OR votes_for IS NOT NULL);
