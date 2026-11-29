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

package org.mlodzirazem.panel.services.panelapi.recruitment.impl;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.recruitment.RecruitmentDuplicateWarnings;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
class DefaultRecruitmentDuplicateWarnings implements RecruitmentDuplicateWarnings {
    private final JdbcTemplate jdbc;

    @Override
    @Transactional(readOnly = true)
    public List<Warning> forEmail(@Nullable String email, @Nullable Long districtId, @Nullable Long excludeCaseId,
                                  @Nullable Long excludeIntakeId, boolean memberRefs) {
        String normalized = email == null ? "" : email.strip().toLowerCase(java.util.Locale.ROOT);

        if (normalized.isEmpty()) {
            return List.of();
        }

        List<Warning> warnings = new ArrayList<>();

        // member_emails is the trigger-maintained, normalised union of domain_email, aliases and private_emails
        jdbc.query("SELECT m.id, m.member_id FROM member_emails e JOIN members m ON m.id = e.member_id "
                + "WHERE e.email = ? ORDER BY m.id",
            (rs, _) -> new MemberRef(rs.getLong(1), rs.getString(2)), normalized)
            .forEach(ref -> warnings.add(new Warning(Kind.MEMBER, null, memberRefs ? ref : null)));

        jdbc.queryForList("SELECT b.name FROM recruitment_cases c JOIN bodies b ON b.id = c.district_body_id "
                + "WHERE c.closed_at IS NULL AND LOWER(c.candidate_email) = ? "
                + "AND (?::bigint IS NULL OR c.district_body_id <> ?) AND (?::bigint IS NULL OR c.id <> ?) "
                + "ORDER BY c.id", String.class, normalized, districtId, districtId, excludeCaseId, excludeCaseId)
            .forEach(name -> warnings.add(new Warning(Kind.OPEN_CASE_OTHER_DISTRICT, name, null)));

        Integer pending = jdbc.queryForObject("SELECT COUNT(*) FROM recruitment_intakes "
                + "WHERE status = 'PENDING' AND LOWER(email) = ? AND (?::bigint IS NULL OR id <> ?)",
            Integer.class, normalized, excludeIntakeId, excludeIntakeId);

        if (pending != null && pending > 0) {
            warnings.add(new Warning(Kind.PENDING_INTAKE, null, null));
        }

        return List.copyOf(warnings);
    }
}
