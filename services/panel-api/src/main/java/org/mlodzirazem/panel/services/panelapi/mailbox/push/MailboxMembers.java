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

package org.mlodzirazem.panel.services.panelapi.mailbox.push;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Optional;

@Component
@RequiredArgsConstructor
class MailboxMembers {
    private final JdbcClient jdbc;

    Optional<Long> byMailAddress(String address) {
        return jdbc.sql("""
                SELECT id FROM members
                WHERE lower(domain_email) = :address
                   OR EXISTS (SELECT 1 FROM unnest(domain_email_aliases) AS alias WHERE lower(alias) = :address)
                ORDER BY id
                LIMIT 1
                """)
            .param("address", address.toLowerCase(Locale.ROOT))
            .query(Long.class)
            .optional();
    }
}
