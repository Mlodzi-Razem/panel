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

-- Cardinality of an organ kind (package A): how many organs of the kind may exist.
--   MANY              any number (teams, circles, districts, commissioner boards - see below)
--   ONE_PER_DISTRICT  at most one organ of the kind under one district (WZO, ZO)
--   ONE_NATIONAL      at most one organ of the kind in the country (ZK, RK, KSK, KKR, KKW, WZ, ...)
-- The numbers are exactly the sets the code used to hold (DefaultBodyService), moved to data so that administrators
-- can set them for kinds they create. Statute rules (member limits, incompatibility pairs) stay in code.
--
-- The district commissioner board is MANY on purpose: a later board is a new body (its 186 days are over for good,
-- art. 44 ust. 3), and the code keeps allowing one only when the earlier one is closed. ZO and a commissioner board
-- in the same district at once is only a warning in the organ composition, never a block.

CREATE TYPE body_cardinality AS ENUM ('MANY', 'ONE_PER_DISTRICT', 'ONE_NATIONAL');

ALTER TABLE body_templates
    ADD COLUMN cardinality body_cardinality NOT NULL DEFAULT 'MANY',
    ADD COLUMN statutory    BOOLEAN         NOT NULL DEFAULT FALSE,
    ADD COLUMN archived_at  timestamptz;

UPDATE body_templates
SET cardinality = CASE
                      WHEN kind IN ('GENERAL_ASSEMBLY', 'NATIONAL_BOARD', 'NATIONAL_COUNCIL', 'PEER_COURT',
                                    'AUDIT_COMMISSION', 'ELECTORAL_COMMISSION', 'PRESS_SPOKESPERSON',
                                    'NATIONAL_IT_PROXY') THEN 'ONE_NATIONAL'::body_cardinality
                      WHEN kind IN ('DISTRICT_ASSEMBLY', 'DISTRICT_BOARD') THEN 'ONE_PER_DISTRICT'::body_cardinality
                      ELSE 'MANY'::body_cardinality END,
    statutory   = TRUE;

COMMENT ON COLUMN body_templates.statutory IS
    'Kinds that follow from the statute (all kinds before 0.0.39): they are never archived and their cardinality never changes.';

-- Guard: the database must already obey what it is about to enforce. Nothing is changed when it does not.
DO
$$
    DECLARE
        problems TEXT;
    BEGIN
        SELECT string_agg(format('%s (%s organs)', t.name, c.n), '; ')
        INTO problems
        FROM body_templates t
                 JOIN (SELECT body_template_id, count(*) AS n FROM bodies GROUP BY body_template_id) c
                      ON c.body_template_id = t.id
        WHERE t.cardinality = 'ONE_NATIONAL'
          AND c.n > 1;

        IF problems IS NOT NULL THEN
            RAISE EXCEPTION 'Organ kinds allow one organ in the country, but there are more: %. Merge or remove the extra organs first - the history is never overwritten.',
                problems;
        END IF;

        SELECT string_agg(format('%s (%s organs under one district)', t.name, c.n), '; ')
        INTO problems
        FROM body_templates t
                 JOIN (SELECT body_template_id, parent_body_id, count(*) AS n
                       FROM bodies
                       GROUP BY body_template_id, parent_body_id) c ON c.body_template_id = t.id
        WHERE t.cardinality = 'ONE_PER_DISTRICT'
          AND c.n > 1;

        IF problems IS NOT NULL THEN
            RAISE EXCEPTION 'Organ kinds allow one organ per district, but there are more: %. Merge or remove the extra organs first - the history is never overwritten.',
                problems;
        END IF;
    END
$$;

-- The database is the last word (the API reports BODY_CARDINALITY before it gets here). The advisory lock serialises
-- two racing inserts of the same kind.
CREATE FUNCTION bodies_enforce_cardinality() RETURNS trigger
    LANGUAGE plpgsql AS
$$
DECLARE
    card  body_cardinality;
    clash BIGINT;
BEGIN
    IF NEW.body_template_id IS NULL THEN
        RETURN NEW;
    END IF;

    SELECT cardinality INTO card FROM body_templates WHERE id = NEW.body_template_id;

    IF card IS NULL OR card = 'MANY' THEN
        RETURN NEW;
    END IF;

    PERFORM pg_advisory_xact_lock(hashtextextended('body-cardinality:' || NEW.body_template_id, 0));

    IF card = 'ONE_NATIONAL' THEN
        SELECT id
        INTO clash
        FROM bodies
        WHERE body_template_id = NEW.body_template_id
          AND id <> NEW.id
        LIMIT 1;
    ELSE
        SELECT id
        INTO clash
        FROM bodies
        WHERE body_template_id = NEW.body_template_id
          AND parent_body_id IS NOT DISTINCT FROM NEW.parent_body_id
          AND id <> NEW.id
        LIMIT 1;
    END IF;

    IF clash IS NOT NULL THEN
        RAISE EXCEPTION 'BODY_CARDINALITY: the organ kind allows only one organ (%)', card
            USING ERRCODE = '23505';
    END IF;

    RETURN NEW;
END
$$;

CREATE TRIGGER bodies_cardinality
    BEFORE INSERT OR UPDATE OF body_template_id, parent_body_id
    ON bodies
    FOR EACH ROW
EXECUTE FUNCTION bodies_enforce_cardinality();
