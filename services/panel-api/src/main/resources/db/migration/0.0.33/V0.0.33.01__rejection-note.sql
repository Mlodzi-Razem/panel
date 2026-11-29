/*
 * Copyright (C) 2025 Stowarzyszenie Młodzi Razem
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

-- The note typed by the case manager when a case is closed as REJECTED: mandatory for the reason OTHER, optional for
-- the others. Free text can quote the candidate, so anonymization wipes it (the CHECKs yield once anonymized_at is set).

ALTER TABLE recruitment_cases
    ADD COLUMN rejection_note TEXT;

ALTER TABLE recruitment_cases
    ADD CONSTRAINT recruitment_cases_rejection_note_check
        CHECK (rejection_note IS NULL OR (status = 'REJECTED' AND char_length(rejection_note) BETWEEN 1 AND 1000));

ALTER TABLE recruitment_cases
    ADD CONSTRAINT recruitment_cases_rejection_other_note_check
        CHECK (rejection_reason IS DISTINCT FROM 'OTHER' OR anonymized_at IS NOT NULL OR rejection_note IS NOT NULL);

-- duplicate warnings look candidates up by lower(e-mail) among open cases and pending submissions
CREATE INDEX recruitment_cases_open_lower_email_idx
    ON recruitment_cases (LOWER(candidate_email)) WHERE closed_at IS NULL;
