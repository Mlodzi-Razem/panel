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

import lombok.extern.slf4j.Slf4j;
import org.mlodzirazem.panel.services.panelapi.community.CalendarClient;
import org.mlodzirazem.panel.services.panelapi.community.ChatMode;
import org.mlodzirazem.panel.services.panelapi.community.ChatSpaceClient;
import org.mlodzirazem.panel.services.panelapi.community.CommunityProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;

/**
 * Chooses the Chat and Calendar implementations from {@code panel.community.*}. A misconfigured {@code google} mode
 * (no space, calendar or key file) stops the startup with a clear message instead of failing on first use.
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(CommunityProperties.class)
class CommunityConfiguration {
    @Bean
    ChatSpaceClient chatSpaceClient(CommunityProperties properties, Clock clock) {
        ChatMode mode = properties.chat();
        log.info("Community chat mode: {}", mode);

        return switch (mode) {
            case DISABLED -> new DisabledChatSpaceClient();
            case DEMO -> new DemoChatSpaceClient(clock);
            case GOOGLE -> {
                yield new GoogleChatSpaceClient(properties, tokens(properties, clock), rest(), clock);
            }
        };
    }

    @Bean
    CalendarClient calendarClient(CommunityProperties properties, Clock clock) {
        ChatMode mode = properties.calendar();
        log.info("Community calendar mode: {}", mode);

        return switch (mode) {
            case DISABLED -> new DisabledCalendarClient();
            case DEMO -> new DemoCalendarClient(clock);
            case GOOGLE -> {
                if (properties.calendarId() == null || properties.calendarId().isBlank()) {
                    throw new IllegalStateException("panel.community.calendar-id is required when calendar-mode is google");
                }
                yield new GoogleCalendarClient(properties.calendarId().strip(), tokens(properties, clock), rest());
            }
        };
    }

    private static GoogleAccessTokens tokens(CommunityProperties properties, Clock clock) {
        if (properties.credentialsFile() == null || properties.credentialsFile().isBlank()) {
            throw new IllegalStateException("panel.community.credentials-file is required for the google mode");
        }

        return GoogleAccessTokens.fromKeyFile(Path.of(properties.credentialsFile().strip()), properties.delegatedUser(),
            rest(), clock);
    }

    private static RestClient rest() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(15));

        return RestClient.builder().requestFactory(factory).build();
    }
}
