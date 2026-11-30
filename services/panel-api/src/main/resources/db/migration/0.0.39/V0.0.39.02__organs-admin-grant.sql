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

-- ORGANS_ADMIN (added in 0.0.38.00): administration of organ kinds, functions and the permission matrix.
-- Owner's decision: the ZK proxy for IT (and the IT team, which administrators create themselves in the UI) holds it.
-- Groups marked is_admin have it by definition (none is marked today; the flag has no other meaning in code).

INSERT INTO body_function_grants (member_type_id, permission_type, scope)
SELECT mt.id, 'ORGANS_ADMIN'::permission_type, 'GLOBAL'::permission_scope
FROM body_template_member_types mt
         JOIN body_templates t ON t.id = mt.body_template_id
WHERE t.kind = 'NATIONAL_IT_PROXY'
ON CONFLICT (member_type_id, permission_type) DO NOTHING;

INSERT INTO body_function_grants (member_type_id, permission_type, scope)
SELECT mt.id, 'ORGANS_ADMIN'::permission_type, 'GLOBAL'::permission_scope
FROM body_template_member_types mt
         JOIN permission_group g ON g.id = mt.permission_group_id
WHERE g.is_admin
ON CONFLICT (member_type_id, permission_type) DO NOTHING;
