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
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.InvalidInputException;
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Resources linked to an organ (managed with the organ catalogue) and the group addresses the organ owns. */
@Service
@RequiredArgsConstructor
public class BodyLinkedResources {
    public static final String GOOGLE_GROUP = "GOOGLE_GROUP";
    public static final String SHARED_MAILBOX = "SHARED_MAILBOX";
    public static final String DRIVE_FOLDER = "DRIVE_FOLDER";
    private static final Set<String> KINDS = Set.of(GOOGLE_GROUP, SHARED_MAILBOX, DRIVE_FOLDER);
    private static final Pattern ADDRESS = Pattern.compile("^[a-z0-9._+-]{1,100}@[a-z0-9.-]{1,100}$");
    private static final Pattern URL = Pattern.compile("^https://[^\\s]{1,280}$");

    private final JdbcClient jdbc;
    private final AuditLog auditLog;

    @Transactional(readOnly = true)
    public List<LinkedResource> list(long bodyId) {
        return jdbc.sql("SELECT id, body_id, kind, address, label FROM body_linked_resources WHERE body_id = :id "
                + "ORDER BY kind, lower(address)")
            .param("id", bodyId)
            .query((rs, row) -> new LinkedResource(rs.getLong("id"), rs.getLong("body_id"), rs.getString("kind"),
                rs.getString("address"), rs.getString("label")))
            .list();
    }

    @Transactional
    public LinkedResource add(long actorMemberId, long bodyId, @Nullable String kind, @Nullable String address, @Nullable String label) {
        String k = kind == null ? "" : kind.strip();

        if (!KINDS.contains(k)) {
            throw new InvalidInputException("INVALID_VALUE", "Unknown kind of linked resource");
        }

        String a = address == null ? "" : address.strip();
        a = k.equals(DRIVE_FOLDER) ? a : a.toLowerCase(Locale.ROOT);

        if (!(k.equals(DRIVE_FOLDER) ? URL : ADDRESS).matcher(a).matches()) {
            throw new InvalidInputException("INVALID_VALUE", k.equals(DRIVE_FOLDER)
                ? "A Drive folder is an https link" : "A group or mailbox is an e-mail address");
        }

        String l = label == null || label.isBlank() ? null : label.strip();

        if (l != null && l.length() > 120) {
            throw new InvalidInputException("INVALID_VALUE", "The label is limited to 120 characters");
        }

        Integer bodies = jdbc.sql("SELECT count(*) FROM bodies WHERE id = :id").param("id", bodyId).query(Integer.class).single();

        if (bodies == 0) {
            throw new NotFoundException("Body", bodyId);
        }

        Integer duplicates = jdbc.sql("SELECT count(*) FROM body_linked_resources WHERE body_id = :b AND kind = :k "
                + "AND lower(address) = lower(:a)").param("b", bodyId).param("k", k).param("a", a).query(Integer.class).single();

        if (duplicates > 0) {
            throw new ConflictException("LINKED_RESOURCE_EXISTS", "This resource is already linked to the organ",
                List.of("address"));
        }

        long id = jdbc.sql("INSERT INTO body_linked_resources (body_id, kind, address, label, created_by_id) "
                + "VALUES (:b, :k, :a, :l, :actor) RETURNING id")
            .param("b", bodyId).param("k", k).param("a", a).param("l", l).param("actor", actorMemberId)
            .query(Long.class).single();

        auditLog.record("bodysync :: linked-resource-add", AuditPayload.of("bodyId", bodyId).withId("resourceId", id)
            .withFields(l == null ? List.of("kind", "address") : List.of("kind", "address", "label")));

        return new LinkedResource(id, bodyId, k, a, l);
    }

    @Transactional
    public void remove(long bodyId, long resourceId) {
        int deleted = jdbc.sql("DELETE FROM body_linked_resources WHERE id = :id AND body_id = :b")
            .param("id", resourceId).param("b", bodyId).update();

        if (deleted == 0) {
            throw new NotFoundException("Linked resource", resourceId);
        }

        auditLog.record("bodysync :: linked-resource-remove", AuditPayload.of("bodyId", bodyId).withId("resourceId", resourceId));
    }

    /** The organ's main group (bodies.email) followed by its linked groups and shared mailboxes, lower-case, distinct. */
    @Transactional(readOnly = true)
    public List<String> groupAddresses(long bodyId) {
        List<String> result = new ArrayList<>();

        jdbc.sql("SELECT lower(btrim(email)) FROM bodies WHERE id = :id AND email IS NOT NULL AND btrim(email) <> ''")
            .param("id", bodyId).query(String.class).list().forEach(result::add);

        for (LinkedResource r : list(bodyId)) {
            if (!r.kind().equals(DRIVE_FOLDER) && !result.contains(r.address().toLowerCase(Locale.ROOT))) {
                result.add(r.address().toLowerCase(Locale.ROOT));
            }
        }

        return result;
    }
}
