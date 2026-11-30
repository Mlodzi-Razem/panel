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

package org.mlodzirazem.panel.services.panelapi.directory.google;

import org.mlodzirazem.panel.services.panelapi.directory.api.GoogleDelegatedToken;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;

/**
 * The Google Directory beans exist only when {@code panel.google.directory.enabled=true}; without it the application
 * (and the stage) contains nothing of Google and needs none of its secrets.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GoogleDirectoryProperties.class)
public class GoogleDirectoryConfiguration {
    @Bean
    @ConditionalOnProperty(name = "panel.google.directory.enabled", havingValue = "true")
    GoogleDirectoryClient googleDirectoryClient(GoogleDirectoryProperties properties, Clock clock) {
        RestClient restClient = RestClient.builder()
            .requestFactory(new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()))
            .build();

        return new GoogleDirectoryClient(properties, new GoogleAccessToken(properties, restClient, clock), restClient);
    }

    /**
     * Always present (it holds no connection and contacts nothing until asked); {@code configured()} is false without a
     * service account key. Used by the mail module for the Gmail sender.
     */
    @Bean
    GoogleDelegatedToken googleDelegatedToken(GoogleDirectoryProperties properties, Clock clock) {
        RestClient restClient = RestClient.builder()
            .requestFactory(new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()))
            .build();

        return new GoogleDelegatedTokens(properties, restClient, clock);
    }
}
