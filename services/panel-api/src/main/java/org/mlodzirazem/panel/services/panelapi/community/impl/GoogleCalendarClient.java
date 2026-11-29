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

package org.mlodzirazem.panel.services.panelapi.community.impl;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.community.CalendarClient;
import org.mlodzirazem.panel.services.panelapi.community.CalendarEvent;
import org.mlodzirazem.panel.services.panelapi.community.ChatMode;
import org.mlodzirazem.panel.services.panelapi.community.CommunityBackendException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/** Google Calendar API v3 {@code events.list} (read-only scope) with {@code singleEvents=true}, soonest first. */
final class GoogleCalendarClient implements CalendarClient {
    static final String SCOPE = "https://www.googleapis.com/auth/calendar.readonly";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final String calendarId;
    private final GoogleAccessTokens tokens;
    private final RestClient rest;

    GoogleCalendarClient(String calendarId, GoogleAccessTokens tokens, RestClient rest) {
        this.calendarId = calendarId;
        this.tokens = tokens;
        this.rest = rest;
    }

    @Override
    public ChatMode mode() {
        return ChatMode.GOOGLE;
    }

    @Override
    public List<CalendarEvent> upcoming(Instant from, int limit) {
        try {
            String body = rest.get()
                .uri(b -> b.scheme("https").host("www.googleapis.com").path("/calendar/v3/calendars/{id}/events")
                    .queryParam("timeMin", from.toString())
                    .queryParam("singleEvents", true)
                    .queryParam("orderBy", "startTime")
                    .queryParam("maxResults", limit)
                    .build(calendarId))
                .header("Authorization", "Bearer " + tokens.bearer(SCOPE))
                .retrieve().body(String.class);

            return parse(JSON.readTree(body == null ? "{}" : body));
        } catch (RestClientResponseException e) {
            throw new CommunityBackendException("CALENDAR_HTTP_" + e.getStatusCode().value());
        } catch (CommunityBackendException e) {
            throw e;
        } catch (RestClientException e) {
            throw new CommunityBackendException("CALENDAR_UNREACHABLE", e);
        } catch (RuntimeException e) {
            throw new CommunityBackendException("CALENDAR_BAD_RESPONSE", e);
        }
    }

    static List<CalendarEvent> parse(JsonNode body) {
        List<CalendarEvent> events = new ArrayList<>();

        for (JsonNode e : body.path("items")) {
            if ("cancelled".equals(e.path("status").asString(""))) {
                continue;
            }

            JsonNode start = e.path("start");
            JsonNode end = e.path("end");
            String title = e.path("summary").asString("(bez tytułu)");
            String id = e.path("id").asString("");
            String location = e.path("location").asString(null);
            String url = e.path("htmlLink").asString(null);

            if (start.has("date")) {
                events.add(new CalendarEvent(id, title, null, null, date(start.path("date").asString("")),
                    date(end.path("date").asString(start.path("date").asString(""))), location, url));
            } else if (start.has("dateTime")) {
                Instant s = instant(start.path("dateTime").asString(""));
                events.add(new CalendarEvent(id, title, s, instant(end.path("dateTime").asString(start.path("dateTime").asString(""))),
                    null, null, location, url));
            }
        }

        return events;
    }

    private static @Nullable LocalDate date(String value) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static @Nullable Instant instant(String value) {
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
