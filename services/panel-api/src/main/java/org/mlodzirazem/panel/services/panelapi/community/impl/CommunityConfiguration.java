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
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.community.CommunityProperties;
import org.mlodzirazem.panel.services.panelapi.directory.api.GoogleDelegatedToken;
import org.mlodzirazem.panel.services.panelapi.directory.api.GoogleServiceToken;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;

@Slf4j
@Configuration
@EnableConfigurationProperties(CommunityProperties.class)
class CommunityConfiguration {
    @Bean
    ChatSpaceClient chatSpaceClient(CommunityProperties properties, Clock clock,
                                    ObjectProvider<GoogleServiceToken> serviceToken,
                                    ObjectProvider<GoogleDelegatedToken> delegatedToken) {
        ChatMode mode = properties.chat();
        log.info("Community chat mode: {}", mode);

        return switch (mode) {
            case DISABLED -> new DisabledChatSpaceClient();
            case DEMO -> new DemoChatSpaceClient(clock);
            case GOOGLE -> {
                yield new GoogleChatSpaceClient(properties, tokens(properties, clock, serviceToken.getIfAvailable(),
                    delegatedToken.getIfAvailable()), rest(), clock);
            }
        };
    }

    @Bean
    CalendarClient calendarClient(CommunityProperties properties, Clock clock,
                                  ObjectProvider<GoogleServiceToken> serviceToken,
                                  ObjectProvider<GoogleDelegatedToken> delegatedToken) {
        ChatMode mode = properties.calendar();
        log.info("Community calendar mode: {}", mode);

        return switch (mode) {
            case DISABLED -> new DisabledCalendarClient();
            case DEMO -> new DemoCalendarClient(clock);
            case GOOGLE -> {
                if (properties.calendarId() == null || properties.calendarId().isBlank()) {
                    throw new IllegalStateException("panel.community.calendar-id is required when calendar-mode is google");
                }
                yield new GoogleCalendarClient(properties.calendarId().strip(),
                    tokens(properties, clock, serviceToken.getIfAvailable(), delegatedToken.getIfAvailable()), rest());
            }
        };
    }

    static AccessTokenSource tokens(CommunityProperties properties, Clock clock, @Nullable GoogleServiceToken serviceToken,
                                    @Nullable GoogleDelegatedToken delegatedToken) {
        if (properties.credentialsFile() != null && !properties.credentialsFile().isBlank()) {
            return GoogleAccessTokens.fromKeyFile(Path.of(properties.credentialsFile().strip()), properties.delegatedUser(),
                rest(), clock);
        }

        String user = properties.delegatedUser() == null ? "" : properties.delegatedUser().strip();

        if (!user.isEmpty()) {
            if (delegatedToken == null || !delegatedToken.configured()) {
                throw new IllegalStateException("panel.community.delegated-user needs panel.community.credentials-file or a configured Google service account");
            }

            return ExternalAccessTokens.delegated(delegatedToken, user);
        }

        if (serviceToken == null || !serviceToken.configured()) {
            throw new IllegalStateException("The google mode needs panel.community.credentials-file or a configured Google service account");
        }

        return ExternalAccessTokens.application(serviceToken);
    }

    private static RestClient rest() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(15));

        return RestClient.builder().requestFactory(factory).build();
    }
}
