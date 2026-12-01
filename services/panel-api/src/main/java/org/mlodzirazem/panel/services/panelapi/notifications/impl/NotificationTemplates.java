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

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationKind;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Validates the parameters of a notification and renders its title and link. Parameters are checked against the closed
 * list of non-personal names ({@link NotificationKind#ALLOWED_PARAMETERS}) and each has a strict shape, so a name, an
 * address or a personal number cannot be passed in by mistake: it would be rejected here, before anything is stored.
 */
final class NotificationTemplates {
    private static final Pattern NUMBER = Pattern.compile("\\d{1,12}");
    private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
    private static final Pattern CODE = Pattern.compile("[A-Z0-9_]{1,64}");
    private static final Pattern ORGAN = Pattern.compile("[^<>@\\p{Cntrl}]{1,120}");
    private static final DateTimeFormatter POLISH_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private NotificationTemplates() {
    }

    static void validate(NotificationKind kind, Map<String, String> params) {
        if (!params.keySet().equals(kind.parameters())) {
            throw new IllegalArgumentException(
                "Notification " + kind + " takes exactly the parameters " + kind.parameters());
        }

        params.forEach((name, value) -> {
            if (!NotificationKind.ALLOWED_PARAMETERS.contains(name)) {
                throw new IllegalArgumentException("Parameter " + name + " is not allowed in a notification");
            }

            Pattern shape = switch (name) {
                case "number", "count" -> NUMBER;
                case "dueDate" -> DATE;
                case "code" -> CODE;
                default -> ORGAN;
            };

            if (!shape.matcher(value).matches()) {
                throw new IllegalArgumentException("Parameter " + name + " of " + kind + " has an invalid shape");
            }
        });
    }

    static String title(NotificationKind kind, Map<String, String> params) {
        String title = kind.titleTemplate();

        for (Map.Entry<String, String> parameter : params.entrySet()) {
            String value = parameter.getKey().equals("dueDate") ? polishDate(parameter.getValue()) : parameter.getValue();
            title = title.replace("{" + parameter.getKey() + "}", value);
        }

        return title;
    }

    static String link(NotificationKind kind, @Nullable Long objectId) {
        return kind.linkTemplate().replace("{objectId}", objectId == null ? "" : objectId.toString());
    }

    private static String polishDate(String iso) {
        try {
            return LocalDate.parse(iso).format(POLISH_DATE);
        } catch (RuntimeException e) {
            return iso;
        }
    }
}
