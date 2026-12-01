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

package org.mlodzirazem.panel.services.panelapi.notifications;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.time.LocalTime;

@ConfigurationProperties("panel.notifications")
public record NotificationProperties(
    Integer retentionDays,
    String panelBaseUrl,
    boolean dryRun,
    Chat chat,
    Mail mail,
    Summary summary
) {
    public record Chat(boolean enabled, LocalTime quietFrom, LocalTime quietTo, Integer maxAttempts, Duration minInterval) {
        public Chat {
            quietFrom = quietFrom == null ? LocalTime.of(22, 0) : quietFrom;
            quietTo = quietTo == null ? LocalTime.of(7, 0) : quietTo;
            maxAttempts = maxAttempts == null ? 6 : maxAttempts;
            minInterval = minInterval == null ? Duration.ofSeconds(1) : minInterval;
        }
    }

    public record Mail(boolean enabled, LocalTime digestAt, Integer maxAttempts) {
        public Mail {
            digestAt = digestAt == null ? LocalTime.of(7, 30) : digestAt;
            maxAttempts = maxAttempts == null ? 6 : maxAttempts;
        }
    }

    public record Summary(boolean enabled) {
    }

    public NotificationProperties {
        retentionDays = retentionDays == null || retentionDays < 1 ? 180 : retentionDays;
        panelBaseUrl = panelBaseUrl == null || panelBaseUrl.isBlank() ? "http://localhost:3000" : panelBaseUrl.strip();
        chat = chat == null ? new Chat(false, null, null, null, null) : chat;
        mail = mail == null ? new Mail(false, null, null) : mail;
        summary = summary == null ? new Summary(true) : summary;
    }

    public static Duration backoff(int attempts) {
        long minutes = Math.min(60, 1L << Math.min(Math.max(attempts - 1, 0), 6));

        return Duration.ofMinutes(minutes);
    }
}
