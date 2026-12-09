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

package org.mlodzirazem.panel.services.panelapi.api.v1.notifications;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.CallerResolver;
import org.mlodzirazem.panel.services.panelapi.core.error.InvalidInputException;
import org.mlodzirazem.panel.services.panelapi.notifications.CategoryPreference;
import org.mlodzirazem.panel.services.panelapi.notifications.DeliveryMode;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationCategory;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationCenter;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationChannel;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationPage;
import org.mlodzirazem.panel.services.panelapi.notifications.PreferenceChange;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/notifications")
@RequiredArgsConstructor
public class NotificationsController {
    private final CallerResolver callers;
    private final NotificationCenter center;

    public record UnreadCount(long unread) {
    }

    public record ReadAll(int marked) {
    }

    public record PreferenceRow(String category, String label, boolean mandatory, Map<String, String> modes) {
    }

    public record Preferences(List<PreferenceRow> categories, Map<String, Boolean> channels) {
    }

    public record PreferenceItem(@Nullable String category, @Nullable String channel, @Nullable String mode) {
    }

    public record SavePreferences(@Nullable List<PreferenceItem> changes) {
    }

    @GetMapping
    public NotificationPage list(@RequestParam(name = "page", defaultValue = "0") int page,
                                 @RequestParam(name = "size", defaultValue = "20") int size,
                                 @RequestParam(name = "unread", defaultValue = "false") boolean unread,
                                 @RequestParam(name = "category", required = false) @Nullable String category) {
        NotificationCategory parsed = null;
        if (category != null && !category.isBlank()) {
            try {
                parsed = NotificationCategory.valueOf(category);
            } catch (IllegalArgumentException e) {
                throw new InvalidInputException("INVALID_CATEGORY", "Unknown notification category");
            }
        }
        return center.list(callers.require().id(), page, size, unread, parsed);
    }

    @GetMapping("/unread-count")
    public UnreadCount unreadCount() {
        return new UnreadCount(center.unreadCount(callers.require().id()));
    }

    @PostMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@PathVariable("id") long id) {
        center.markRead(callers.require().id(), id);
    }

    @PostMapping("/read-all")
    public ReadAll readAll() {
        return new ReadAll(center.markAllRead(callers.require().id()));
    }

    @GetMapping("/preferences")
    public Preferences preferences() {
        return view(center.preferences(callers.require().id()));
    }

    @PutMapping("/preferences")
    public Preferences save(@RequestBody SavePreferences request) {
        List<PreferenceChange> changes = new ArrayList<>();

        for (PreferenceItem item : request.changes() == null ? List.<PreferenceItem>of() : request.changes()) {
            changes.add(new PreferenceChange(parse(NotificationCategory.class, item.category(), "category"),
                parse(NotificationChannel.class, item.channel(), "channel"),
                parse(DeliveryMode.class, item.mode(), "mode")));
        }

        return view(center.savePreferences(callers.require().id(), changes));
    }

    private Preferences view(List<CategoryPreference> rows) {
        Map<String, Boolean> channels = new java.util.LinkedHashMap<>();
        center.availableChannels().forEach((channel, on) -> channels.put(channel.name(), on));

        return new Preferences(rows.stream().map(row -> {
            Map<String, String> modes = new java.util.LinkedHashMap<>();
            new EnumMap<>(row.modes()).forEach((channel, mode) -> modes.put(channel.name(), mode.name()));

            return new PreferenceRow(row.category().name(), row.label(), row.mandatory(), modes);
        }).toList(), channels);
    }

    private static <E extends Enum<E>> E parse(Class<E> type, @Nullable String value, String field) {
        try {
            return Enum.valueOf(type, value == null ? "" : value.strip());
        } catch (IllegalArgumentException e) {
            throw new InvalidInputException("INVALID_VALUE", "Unknown " + field);
        }
    }
}
