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

package org.mlodzirazem.panel.services.panelapi.bodysync;

import lombok.RequiredArgsConstructor;
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AccessPreviewService {
    private final JdbcClient jdbc;
    private final BodyLinkedResources resources;
    private final BodySyncService sync;

    @Transactional(readOnly = true)
    public AccessPreview preview(long bodyId, long memberTypeId) {
        String mainGroup = jdbc.sql("SELECT NULLIF(lower(btrim(email)), '') FROM bodies WHERE id = :id")
            .param("id", bodyId).query(String.class).optional()
            .orElseThrow(() -> new NotFoundException("Body", bodyId));

        String functionName = jdbc.sql("SELECT mt.name FROM body_template_member_types mt JOIN bodies b "
                + "ON b.body_template_id = mt.body_template_id WHERE mt.id = :mt AND b.id = :b")
            .param("mt", memberTypeId).param("b", bodyId).query(String.class).optional()
            .orElseThrow(() -> new NotFoundException("Member type", memberTypeId));

        List<AccessPreview.PermissionLine> permissions = new ArrayList<>(jdbc.sql(
                "SELECT p.permission_type::text AS permission, g.scope::text AS scope "
                    + "FROM body_template_member_types mt JOIN permission_group g ON g.id = mt.permission_group_id "
                    + "JOIN permission_group_permissions p ON p.permission_group_id = g.id WHERE mt.id = :mt")
            .param("mt", memberTypeId)
            .query((rs, i) -> new AccessPreview.PermissionLine(rs.getString("permission"), rs.getString("scope")))
            .list());

        jdbc.sql("SELECT permission_type::text AS permission, scope::text AS scope FROM body_function_grants "
                + "WHERE member_type_id = :mt")
            .param("mt", memberTypeId)
            .query((rs, i) -> new AccessPreview.PermissionLine(rs.getString("permission"), rs.getString("scope")))
            .list().forEach(extra -> {
                permissions.removeIf(p -> p.permission().equals(extra.permission()));
                permissions.add(extra);
            });

        permissions.sort(java.util.Comparator.comparing(AccessPreview.PermissionLine::permission));

        List<AccessPreview.ChatSpace> chat = chatSpaces(bodyId);

        return new AccessPreview(functionName, mainGroup, resources.list(bodyId), chat, List.copyOf(permissions),
            sync.mode().name());
    }

    @Transactional(readOnly = true)
    public List<AccessPreview.ChatSpace> chatSpaces(long bodyId) {
        return jdbc.sql("SELECT id, COALESCE(display_name_cached, 'Chat') AS name, provider, space_name, purpose "
                + "FROM chat_channel_bindings WHERE owner_kind IN ('BODY', 'DISTRICT') AND owner_ref = :ref AND state = 'ACTIVE' ORDER BY id")
            .param("ref", Long.toString(bodyId))
            .query((rs, i) -> new AccessPreview.ChatSpace(rs.getLong("id"), rs.getString("name"), rs.getString("provider"),
                rs.getString("space_name"), "CHANNEL".equals(rs.getString("purpose"))))
            .list();
    }
}
