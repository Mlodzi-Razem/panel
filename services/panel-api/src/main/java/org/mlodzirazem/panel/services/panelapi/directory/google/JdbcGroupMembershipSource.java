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

package org.mlodzirazem.panel.services.panelapi.directory.google;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Reads the register: {@code bodies.email} is the main Google group of the body, {@code body_linked_resources} (groups and shared mailboxes) add
 * further ones with the same members; mandates that are VOIDED, not yet started or
 * already ended do not count (history stays untouched, only the current picture is projected).
 */
@Component
@RequiredArgsConstructor
class JdbcGroupMembershipSource implements GroupMembershipSource {
    private final JdbcClient jdbc;

    @Override
    public Map<String, Set<String>> desiredMembership(LocalDate today) {
        Map<String, Set<String>> desired = new LinkedHashMap<>();

        jdbc.sql("""
                SELECT lower(btrim(email)) FROM bodies WHERE email IS NOT NULL AND btrim(email) <> ''
                UNION
                SELECT lower(btrim(address)) FROM body_linked_resources WHERE kind IN ('GOOGLE_GROUP', 'SHARED_MAILBOX')
                """)
            .query(String.class)
            .list()
            .forEach(group -> desired.put(group, new LinkedHashSet<>()));

        jdbc.sql("""
                SELECT DISTINCT g.group_email, lower(btrim(m.domain_email)) AS member_email
                FROM body_memberships bm
                         JOIN (SELECT id AS body_id, lower(btrim(email)) AS group_email
                               FROM bodies
                               WHERE email IS NOT NULL AND btrim(email) <> ''
                               UNION
                               SELECT body_id, lower(btrim(address))
                               FROM body_linked_resources
                               WHERE kind IN ('GOOGLE_GROUP', 'SHARED_MAILBOX')) g ON g.body_id = bm.body_id
                         JOIN members m ON m.id = bm.member_id
                WHERE bm.status = 'ACTIVE'
                  AND bm.valid_from <= :today
                  AND (bm.valid_to IS NULL OR bm.valid_to > :today)
                  AND m.domain_email IS NOT NULL AND btrim(m.domain_email) <> ''
                """)
            .param("today", today)
            .query((rs, row) -> new String[]{rs.getString("group_email"), rs.getString("member_email")})
            .list()
            .forEach(pair -> desired.computeIfAbsent(pair[0], g -> new LinkedHashSet<>()).add(pair[1]));

        return desired;
    }
}
