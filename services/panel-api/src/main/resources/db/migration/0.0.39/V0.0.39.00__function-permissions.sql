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

-- Permissions per function (organ administration, package A).
--
-- Until now a function pointed at a shared permission group (one scope for the whole group), so editing one function
-- would have changed every function using the same group. The matrix editor needs one row per (function, permission)
-- with its own scope: body_function_grants. It is filled from the groups here, one to one, so that nobody's
-- effective permissions change (the migration test compares them). The groups stay as they were: they are the
-- record of the starting state and the template a function created by SQL (tests, seeds) copies from.

-- Same name and shape as package B (0.0.40) uses: its migration may run on top of this table.
CREATE TABLE IF NOT EXISTS body_function_grants
(
    member_type_id  BIGINT           NOT NULL REFERENCES body_template_member_types (id) ON DELETE CASCADE,
    permission_type permission_type  NOT NULL,
    scope           permission_scope NOT NULL,
    PRIMARY KEY (member_type_id, permission_type)
);

COMMENT ON TABLE body_function_grants IS
    'Effective permissions of a function (body_template_member_types): one scope per permission. Edited in the matrix of /ustawienia/organy. Replaces reading permission_group_permissions at runtime (0.0.39).';

INSERT INTO body_function_grants (member_type_id, permission_type, scope)
SELECT mt.id, gp.permission_type, g.scope
FROM body_template_member_types mt
         JOIN permission_group g ON g.id = mt.permission_group_id
         JOIN permission_group_permissions gp ON gp.permission_group_id = g.id;

-- A function created by SQL with a permission group (tests, seeds) starts with the group's permissions. Functions
-- created by the administration API have no group and get their permissions from the matrix.
ALTER TABLE body_template_member_types
    ALTER COLUMN permission_group_id DROP NOT NULL,
    ADD COLUMN archived_at timestamptz;

COMMENT ON COLUMN body_template_member_types.permission_group_id IS
    'Legacy (0.0.39): the starting template of the function; the runtime reads body_function_grants.';
COMMENT ON COLUMN body_template_member_types.archived_at IS
    'A function that is archived cannot be given to anyone any more; mandates in its history stay as they are.';

CREATE FUNCTION body_function_grants_from_group() RETURNS trigger
    LANGUAGE plpgsql AS
$$
BEGIN
    IF NEW.permission_group_id IS NOT NULL THEN
        INSERT INTO body_function_grants (member_type_id, permission_type, scope)
        SELECT NEW.id, gp.permission_type, g.scope
        FROM permission_group g
                 JOIN permission_group_permissions gp ON gp.permission_group_id = g.id
        WHERE g.id = NEW.permission_group_id
        ON CONFLICT DO NOTHING;

        IF EXISTS (SELECT 1 FROM permission_group WHERE id = NEW.permission_group_id AND is_admin) THEN
            INSERT INTO body_function_grants (member_type_id, permission_type, scope)
            VALUES (NEW.id, 'ORGANS_ADMIN', 'GLOBAL')
            ON CONFLICT DO NOTHING;
        END IF;
    END IF;

    RETURN NULL;
END
$$;

CREATE TRIGGER body_template_member_types_copy_permissions
    AFTER INSERT
    ON body_template_member_types
    FOR EACH ROW
EXECUTE FUNCTION body_function_grants_from_group();
