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
-- ORGANS_ADMIN: administration of organ kinds, their functions and the permission matrix (IT team, ZK proxy for IT).
-- BODY_COMPOSITION_MANAGE: editing who sits in an organ and in which function.
-- Own migration: PostgreSQL cannot use a new enum value in the transaction that added it; grants come later.

ALTER TYPE permission_type ADD VALUE IF NOT EXISTS 'ORGANS_ADMIN';
ALTER TYPE permission_type ADD VALUE IF NOT EXISTS 'BODY_COMPOSITION_MANAGE';
