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

package org.mlodzirazem.panel.services.panelapi.mailbox.impl;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Contact;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.SharedMailbox;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

interface MailDirectory {
    MailDirectory NONE = new MailDirectory() {
        @Override
        public Optional<String> name(long memberId) {
            return Optional.empty();
        }

        @Override
        public List<Contact> search(String query, int limit) {
            return List.of();
        }

        @Override
        public List<Contact> people(String query, int limit) {
            return List.of();
        }

        @Override
        public Optional<String> nameByEmail(String email) {
            return Optional.empty();
        }

        @Override
        public List<SharedMailbox> sharedMailboxes(long memberId) {
            return List.of();
        }
    };

    String MEMBER_CONTACTS = """
        SELECT coalesce(nullif(btrim(preferred_name), ''), nullif(btrim(formal_name), ''), '') AS name,
               domain_email AS email
        FROM members
        WHERE status = 'ACTIVE'
          AND domain_email IS NOT NULL
          AND (lower(coalesce(preferred_name, '')) LIKE :pattern ESCAPE '\\'
               OR lower(coalesce(formal_name, '')) LIKE :pattern ESCAPE '\\'
               OR lower(domain_email) LIKE :pattern ESCAPE '\\')
        """;

    Optional<String> name(long memberId);

    List<Contact> search(String query, int limit);

    List<Contact> people(String query, int limit);

    Optional<String> nameByEmail(String email);

    List<SharedMailbox> sharedMailboxes(long memberId);

    static MailDirectory of(JdbcClient jdbc) {
        return new MailDirectory() {
            @Override
            public Optional<String> name(long memberId) {
                return jdbc.sql("""
                        SELECT coalesce(nullif(btrim(preferred_name), ''), nullif(btrim(formal_name), ''))
                        FROM members WHERE id = :id
                        """)
                    .param("id", memberId)
                    .query(String.class)
                    .optional();
            }

            @Override
            public List<Contact> search(String query, int limit) {
                String pattern = "%" + escape(query.strip().toLowerCase(Locale.ROOT)) + "%";

                return jdbc.sql("""
                        SELECT name, email FROM (
                            """ + MEMBER_CONTACTS + """
                            UNION
                            SELECT b.name AS name, btrim(b.email) AS email
                            FROM bodies b
                            WHERE b.email IS NOT NULL AND btrim(b.email) <> ''
                              AND (lower(b.name) LIKE :pattern ESCAPE '\\' OR lower(b.email) LIKE :pattern ESCAPE '\\')
                            UNION
                            SELECT coalesce(nullif(btrim(r.label), ''), b.name) AS name, btrim(r.address) AS email
                            FROM body_linked_resources r
                                     JOIN bodies b ON b.id = r.body_id
                            WHERE r.kind IN ('GOOGLE_GROUP', 'SHARED_MAILBOX')
                              AND (lower(b.name) LIKE :pattern ESCAPE '\\'
                                   OR lower(coalesce(r.label, '')) LIKE :pattern ESCAPE '\\'
                                   OR lower(r.address) LIKE :pattern ESCAPE '\\')
                        ) found
                        ORDER BY name, email
                        LIMIT :limit
                        """)
                    .param("pattern", pattern)
                    .param("limit", limit)
                    .query((rs, row) -> new Contact(rs.getString("name"), rs.getString("email")))
                    .list();
            }

            @Override
            public List<Contact> people(String query, int limit) {
                String pattern = "%" + escape(query.strip().toLowerCase(Locale.ROOT)) + "%";

                return jdbc.sql("SELECT name, email FROM (" + MEMBER_CONTACTS + ") found ORDER BY name, email LIMIT :limit")
                    .param("pattern", pattern)
                    .param("limit", limit)
                    .query((rs, row) -> new Contact(rs.getString("name"), rs.getString("email")))
                    .list();
            }

            @Override
            public Optional<String> nameByEmail(String email) {
                return jdbc.sql("""
                        SELECT name FROM (
                            SELECT 1 AS rank, id,
                                   coalesce(nullif(btrim(preferred_name), ''), nullif(btrim(formal_name), '')) AS name
                            FROM members
                            WHERE lower(domain_email) = :email
                               OR EXISTS (SELECT 1 FROM unnest(domain_email_aliases) AS alias WHERE lower(alias) = :email)
                            UNION ALL
                            SELECT 2, id, name FROM bodies WHERE lower(btrim(email)) = :email
                        ) found
                        WHERE name IS NOT NULL
                        ORDER BY rank, id
                        LIMIT 1
                        """)
                    .param("email", email.strip().toLowerCase(Locale.ROOT))
                    .query(String.class)
                    .optional();
            }

            @Override
            public List<SharedMailbox> sharedMailboxes(long memberId) {
                return jdbc.sql("""
                        SELECT DISTINCT ON (lower(g.address)) g.body_id, g.name, lower(g.address) AS address
                        FROM body_memberships bm
                                 JOIN (SELECT b.id AS body_id, b.name, btrim(b.email) AS address, 0 AS rank
                                       FROM bodies b
                                       WHERE b.email IS NOT NULL AND btrim(b.email) <> ''
                                       UNION ALL
                                       SELECT r.body_id, coalesce(nullif(btrim(r.label), ''), b.name), btrim(r.address), 1
                                       FROM body_linked_resources r
                                                JOIN bodies b ON b.id = r.body_id
                                       WHERE r.kind IN ('GOOGLE_GROUP', 'SHARED_MAILBOX')) g ON g.body_id = bm.body_id
                        WHERE bm.member_id = :member
                          AND bm.status = 'ACTIVE'
                          AND bm.valid_from <= CURRENT_DATE
                          AND (bm.valid_to IS NULL OR bm.valid_to > CURRENT_DATE)
                        ORDER BY lower(g.address), g.rank, g.body_id
                        """)
                    .param("member", memberId)
                    .query((rs, row) -> new SharedMailbox(rs.getLong("body_id"), rs.getString("name"), rs.getString("address")))
                    .list()
                    .stream()
                    .sorted(java.util.Comparator.comparing(SharedMailbox::name, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(SharedMailbox::address))
                    .toList();
            }

            private static String escape(@Nullable String value) {
                return value == null ? "" : value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
            }
        };
    }
}
