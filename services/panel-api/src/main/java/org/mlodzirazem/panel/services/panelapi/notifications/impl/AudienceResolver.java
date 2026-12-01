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

package org.mlodzirazem.panel.services.panelapi.notifications.impl;

import lombok.RequiredArgsConstructor;
import org.mlodzirazem.panel.services.panelapi.members.EffectivePermissions;
import org.mlodzirazem.panel.services.panelapi.members.PermissionService;
import org.mlodzirazem.panel.services.panelapi.notifications.Audience;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionScope;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Turns an {@link Audience} into member ids at the moment of the event. Permissions are never read from a snapshot:
 * the candidates come from the current mandates and each candidate's effective permissions (which already account for
 * suspended competences and removed members) decide.
 */
@Component
@RequiredArgsConstructor
class AudienceResolver {
    private final JdbcClient jdbc;
    private final PermissionService permissions;
    private final Clock clock;

    /** Distinct recipients in id order, so the result is stable. */
    List<Long> resolve(Audience audience) {
        Set<Long> result = new TreeSet<>();

        switch (audience) {
            case Audience.OfMember of -> result.addAll(notRemoved(List.of(of.memberId())));
            case Audience.AllMembers ignored -> result.addAll(jdbc.sql(
                "SELECT id FROM members WHERE status::text <> 'REMOVED' ORDER BY id").query(Long.class).list());
            case Audience.BodyMembers body -> result.addAll(notRemoved(jdbc.sql(
                    "SELECT DISTINCT bm.member_id FROM body_memberships bm WHERE bm.body_id = :body"
                        + " AND bm.status::text = 'ACTIVE' AND bm.valid_from <= :today"
                        + " AND (bm.valid_to IS NULL OR bm.valid_to > :today)")
                .param("body", body.bodyId()).param("today", today()).query(Long.class).list())
                .stream().filter(id -> !body.excluded().contains(id)).toList());
            case Audience.WithPermission rule -> {
                List<Long> candidates = jdbc.sql(
                        "SELECT DISTINCT bm.member_id FROM body_memberships bm"
                            + " JOIN body_function_grants g ON g.member_type_id = bm.member_type_id"
                            + " WHERE g.permission_type = CAST(:permission AS permission_type)"
                            + " AND bm.status::text = 'ACTIVE' AND bm.valid_from <= :today"
                            + " AND (bm.valid_to IS NULL OR bm.valid_to > :today)")
                    .param("permission", rule.permission().name()).param("today", today())
                    .query(Long.class).list();

                for (Long candidate : candidates) {
                    EffectivePermissions effective = permissions.of(candidate);
                    boolean applies = rule.districtId() == null
                        ? effective.canGlobally(rule.permission())
                        : rule.localOnly()
                            ? effective.grants().stream().anyMatch(g -> g.permission() == rule.permission()
                                && g.scope() == PermissionScope.LOCAL && rule.districtId().equals(g.targetId()))
                            : effective.canInDistrict(rule.permission(), rule.districtId());

                    if (applies) {
                        result.add(candidate);
                    }
                }
            }
        }

        return List.copyOf(result);
    }

    private List<Long> notRemoved(List<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }

        return jdbc.sql("SELECT id FROM members WHERE status::text <> 'REMOVED' AND id IN (:ids)")
            .param("ids", ids).query(Long.class).list();
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
