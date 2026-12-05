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

package org.mlodzirazem.panel.services.panelapi.api.v1.chat;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "panel.chatclient.enabled", havingValue = "true")
public class ChatTeamsQuery {
    private static final Pattern ID = Pattern.compile("^[0-9]{1,18}$");
    private static final Pattern SPACE = Pattern.compile("^spaces/[A-Za-z0-9_-]{1,128}$");
    private static final int MAX_SPACES = 500;

    private final JdbcClient jdbc;
    private final Clock clock;

    public record Channel(String space, String name) {
    }

    public record Team(
        String key,
        String kind,
        @Nullable Long bodyId,
        String name,
        String shortName,
        @Nullable Integer accessCount,
        @Nullable String driveUrl,
        List<Channel> channels
    ) {
    }

    public record Teams(List<Team> teams) {
    }

    private record Binding(String kind, String ref, String space, @Nullable String displayName, @Nullable String driveUrl) {
    }

    @Transactional(readOnly = true)
    public Teams list(List<String> spaces) {
        List<String> wanted = spaces.stream()
            .filter(space -> space != null && SPACE.matcher(space).matches())
            .distinct()
            .limit(MAX_SPACES)
            .toList();

        if (wanted.isEmpty()) {
            return new Teams(List.of());
        }

        List<Binding> bindings = jdbc.sql("SELECT owner_kind, owner_ref, space_name, display_name_cached, drive_folder_url "
                + "FROM chat_channel_bindings WHERE provider = 'GOOGLE_CHAT' AND state = 'ACTIVE' "
                + "AND space_name IN (:spaces) ORDER BY id")
            .param("spaces", wanted)
            .query((rs, i) -> new Binding(rs.getString("owner_kind"), rs.getString("owner_ref"), rs.getString("space_name"),
                rs.getString("display_name_cached"), rs.getString("drive_folder_url")))
            .list();

        List<Long> bodyIds = bindings.stream()
            .filter(b -> (b.kind().equals("BODY") || b.kind().equals("DISTRICT")) && ID.matcher(b.ref()).matches())
            .map(b -> Long.parseLong(b.ref()))
            .distinct()
            .toList();

        Map<Long, String> names = new HashMap<>();
        Map<Long, Integer> counts = new HashMap<>();
        Map<Long, String> drives = new HashMap<>();

        if (!bodyIds.isEmpty()) {
            jdbc.sql("SELECT id, name FROM bodies WHERE id IN (:ids)").param("ids", bodyIds)
                .query((rs, i) -> {
                    names.put(rs.getLong("id"), rs.getString("name"));

                    return 0;
                }).list();
            jdbc.sql("SELECT body_id, count(DISTINCT member_id) AS n FROM body_memberships WHERE body_id IN (:ids) "
                    + "AND status = 'ACTIVE' AND valid_from <= :today AND (valid_to IS NULL OR valid_to > :today) GROUP BY body_id")
                .param("ids", bodyIds).param("today", LocalDate.now(clock))
                .query((rs, i) -> {
                    counts.put(rs.getLong("body_id"), rs.getInt("n"));

                    return 0;
                }).list();
            jdbc.sql("SELECT DISTINCT ON (body_id) body_id, address FROM body_linked_resources "
                    + "WHERE kind = 'DRIVE_FOLDER' AND body_id IN (:ids) ORDER BY body_id, id")
                .param("ids", bodyIds)
                .query((rs, i) -> {
                    drives.put(rs.getLong("body_id"), rs.getString("address"));

                    return 0;
                }).list();
        }

        Map<String, Team> teams = new LinkedHashMap<>();

        for (Binding b : bindings) {
            boolean body = (b.kind().equals("BODY") || b.kind().equals("DISTRICT")) && ID.matcher(b.ref()).matches();
            Long bodyId = body ? Long.parseLong(b.ref()) : null;
            String key = b.kind() + ":" + b.ref();
            String name = body ? names.getOrDefault(bodyId, b.displayName() == null ? b.ref() : b.displayName())
                : (b.kind().equals("COMMUNITY") ? "Młodzi Razem" : b.ref());
            String drive = body && drives.containsKey(bodyId) ? drives.get(bodyId) : b.driveUrl();
            Team team = teams.computeIfAbsent(key, k -> new Team(k, b.kind(), bodyId, name, initials(name),
                body ? counts.getOrDefault(bodyId, 0) : null, drive, new ArrayList<>()));

            team.channels().add(new Channel(b.space(), channelName(b.displayName(), name)));
        }

        return new Teams(List.copyOf(teams.values()));
    }

    private static String channelName(@Nullable String cached, String team) {
        if (cached == null || cached.isBlank()) {
            return team;
        }

        return cached.strip();
    }

    static String initials(String name) {
        StringBuilder out = new StringBuilder();

        for (String word : name.strip().split("[\\s_-]+")) {
            if (word.isEmpty() || !Character.isLetterOrDigit(word.codePointAt(0))) {
                continue;
            }

            out.appendCodePoint(Character.toUpperCase(word.codePointAt(0)));

            if (out.length() >= 2) {
                break;
            }
        }

        return out.isEmpty() ? "?" : out.toString().toUpperCase(Locale.ROOT);
    }
}
