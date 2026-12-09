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
package org.mlodzirazem.panel.services.panelapi.elections.impl;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionEventRecorded;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionEventType;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.sql.Types;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;

@Component
@RequiredArgsConstructor
class ElectionEventLog {
    private final JdbcClient jdbc;
    private final ApplicationEventPublisher events;

    void log(
        long electionId,
        ElectionEventType type,
        @Nullable Long actorMemberId,
        Collection<String> fields,
        Map<String, Long> ids,
        @Nullable String reason,
        @Nullable String decisionReference
    ) {
        jdbc.sql("""
                INSERT INTO election_events (election_id, event_type, actor_member_id, payload, reason, decision_reference)
                VALUES (:election, :type, :actor, CAST(:payload AS JSONB), :reason, :reference)
                """)
            .param("election", electionId)
            .param("type", type.name())
            .param("actor", actorMemberId, Types.BIGINT)
            .param("payload", payload(fields, ids))
            .param("reason", reason, Types.VARCHAR)
            .param("reference", decisionReference, Types.VARCHAR)
            .update();

        events.publishEvent(new ElectionEventRecorded(electionId, type, ids));
    }

    boolean exists(long electionId, ElectionEventType type) {
        Integer count = jdbc.sql("SELECT COUNT(*) FROM election_events WHERE election_id = :election AND event_type = :type")
                            .param("election", electionId)
                            .param("type", type.name())
                            .query(Integer.class)
                            .single();

        return count > 0;
    }

    @Nullable Instant firstOccurrence(long electionId, ElectionEventType type) {
        return jdbc.sql("SELECT MIN(created_at) FROM election_events WHERE election_id = :election AND event_type = :type")
                   .param("election", electionId)
                   .param("type", type.name())
                   .query(Instant.class)
                   .optional()
                   .orElse(null);
    }

    static String payload(Collection<String> fields, Map<String, Long> ids) {
        StringBuilder json = new StringBuilder("{\"fields\":[");
        boolean first = true;

        for (String field : new TreeSet<>(fields)) {
            json.append(first ? "" : ",").append('"').append(field).append('"');
            first = false;
        }

        json.append("],\"ids\":{");
        first = true;

        for (Map.Entry<String, Long> id : new LinkedHashMap<>(ids).entrySet()) {
            json.append(first ? "" : ",").append('"').append(id.getKey()).append("\":").append(id.getValue());
            first = false;
        }

        return json.append("}}").toString();
    }
}
