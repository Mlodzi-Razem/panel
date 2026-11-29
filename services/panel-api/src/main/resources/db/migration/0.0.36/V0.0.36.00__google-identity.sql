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

-- Google Workspace sign-in (fork GW). member_identities already holds the immutable Google "sub" per member
-- (provider GOOGLE, UNIQUE (provider, subject) and UNIQUE (member_id, provider)); this migration records HOW an
-- identity got linked and for which hosted domain, and lets alias addresses be matched by index.
-- No data is rewritten: rows linked before this migration stay with linked_via = NULL.

ALTER TABLE member_identities
    ADD COLUMN linked_via    TEXT,
    ADD COLUMN hosted_domain TEXT;

ALTER TABLE member_identities
    ADD CONSTRAINT member_identities_linked_via_check
        CHECK (linked_via IS NULL OR linked_via IN ('DOMAIN_EMAIL', 'ALIAS', 'EMPLOYEE_ID', 'DIRECTORY_SYNC', 'ADMIN'));

-- Alias addresses (imie.numer.nazwisko@, older spellings) resolve a first sign-in; the stored values are
-- lower-cased by the application, the index serves the exact-match array lookup.
CREATE INDEX members_domain_email_aliases_gin_idx ON members USING GIN (domain_email_aliases);
