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

package org.mlodzirazem.panel.services.panelapi.api.v1.start;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.announcements.Announcement;
import org.mlodzirazem.panel.services.panelapi.announcements.AnnouncementBody;
import org.mlodzirazem.panel.services.panelapi.announcements.AnnouncementFeed;
import org.mlodzirazem.panel.services.panelapi.announcements.AnnouncementService;
import org.mlodzirazem.panel.services.panelapi.announcements.NewAnnouncement;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.Caller;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.CallerResolver;
import org.mlodzirazem.panel.services.panelapi.community.CalendarClient;
import org.mlodzirazem.panel.services.panelapi.community.CalendarEvent;
import org.mlodzirazem.panel.services.panelapi.community.ChatMode;
import org.mlodzirazem.panel.services.panelapi.community.CommunityBackendException;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Data of the start page that no other endpoint has: quick links, organ announcements and the calendar. Everything is
 * for members only (the caller must be linked to a member); publishing needs a mandate in the organ or BODIES_MANAGE.
 */
@RestController
@RequestMapping("/start")
@RequiredArgsConstructor
@Transactional
@EnableConfigurationProperties(StartProperties.class)
public class StartController {
    private static final List<String> LINK_KEYS = List.of("mail", "chat", "calendar", "drive", "wiki", "help");
    private static final int EVENTS_MAX = 20;

    private final CallerResolver callers;
    private final StartProperties properties;
    private final AnnouncementService announcements;
    private final CalendarClient calendar;
    private final Clock clock;

    public record QuickLink(String key, String url) {
    }

    public record LinksResponse(List<QuickLink> links) {
    }

    public record AnnouncementsResponse(@Nullable Announcement urgent, List<Announcement> items,
                                        List<AnnouncementBody> publishableBodies) {
    }

    public record PublishRequest(@Nullable Long bodyId, @Nullable String title, @Nullable String content,
                                 @Nullable String linkUrl, @Nullable LocalDate urgentUntil) {
    }

    public record EventsResponse(ChatMode mode, @Nullable String errorCode, List<CalendarEvent> events) {
    }

    @GetMapping("/links")
    public LinksResponse links() {
        callers.require();

        return new LinksResponse(LINK_KEYS.stream()
            .filter(key -> safe(properties.links().get(key)))
            .map(key -> new QuickLink(key, properties.links().get(key).strip()))
            .toList());
    }

    @GetMapping("/announcements")
    public AnnouncementsResponse list(@RequestParam(name = "limit", defaultValue = "10") int limit) {
        Caller caller = callers.require();
        AnnouncementFeed feed = announcements.feed(limit);

        return new AnnouncementsResponse(feed.urgent(), feed.items(),
            announcements.publishableBodies(caller.id(), caller.canManageBodies()));
    }

    @PostMapping("/announcements")
    @ResponseStatus(HttpStatus.CREATED)
    public Announcement publish(@RequestBody PublishRequest request) {
        Caller caller = callers.require();

        return announcements.publish(caller.id(), caller.canManageBodies(), new NewAnnouncement(
            request.bodyId() == null ? 0 : request.bodyId(), request.title(), request.content(), request.linkUrl(),
            request.urgentUntil()));
    }

    @PostMapping("/announcements/{id}/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@PathVariable("id") long id) {
        Caller caller = callers.require();
        announcements.withdraw(caller.id(), caller.canManageBodies(), id);
    }

    @GetMapping("/events")
    public EventsResponse events(@RequestParam(name = "limit", defaultValue = "5") int limit) {
        callers.require();

        try {
            return new EventsResponse(calendar.mode(), null,
                calendar.upcoming(clock.instant(), Math.max(1, Math.min(limit, EVENTS_MAX))));
        } catch (CommunityBackendException e) {
            return new EventsResponse(calendar.mode(), e.code(), List.of());
        }
    }

    private static boolean safe(@Nullable String url) {
        return url != null && url.strip().matches("(?i)^https?://\\S+$");
    }
}
