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
import java.util.List;

/**
 * The Google Directory beans exist only when {@code panel.google.directory.enabled=true}; without it the application
 * (and the stage) contains nothing of Google and needs none of its secrets.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({GoogleDirectoryProperties.class, GoogleWorkloadIdentityProperties.class})
public class GoogleDirectoryConfiguration {
    /** Buildings API; needed only by the business-card sync, and added to the domain-wide delegation by the owner. */
    static final String BUILDINGS_SCOPE = "https://www.googleapis.com/auth/admin.directory.resource.calendar";

    @Bean
    @ConditionalOnProperty(name = "panel.google.directory.enabled", havingValue = "true")
    GoogleDirectoryClient googleDirectoryClient(GoogleDirectoryProperties properties, GoogleJwtSigner signer, Clock clock) {
        RestClient restClient = restClient();

        // Buildings need their own scope; a token of its own keeps users and groups working where the delegation lacks it.
        GoogleDirectoryProperties buildingsScope = new GoogleDirectoryProperties(properties.enabled(), properties.writeEnabled(),
            properties.workspaceDomain(), properties.customer(), properties.serviceAccountEmail(), properties.privateKey(),
            properties.delegatedAdmin(), properties.apiUrl(), properties.tokenUrl(), List.of(BUILDINGS_SCOPE));

        return new GoogleDirectoryClient(properties, new GoogleAccessToken(properties, signer, restClient, clock),
            new GoogleAccessToken(buildingsScope, signer, restClient, clock), restClient);
    }

    /**
     * How the Panel service account signs: keyless through workload identity when
     * {@code panel.google.workload-identity.enabled}, otherwise with {@code panel.google.directory.private-key}.
     */
    @Bean
    GoogleJwtSigner googleJwtSigner(GoogleDirectoryProperties properties, GoogleWorkloadIdentityProperties workloadIdentity,
                                    Clock clock) {
        return workloadIdentity.enabled()
            ? new WorkloadIdentityJwtSigner(workloadIdentity, properties.serviceAccountEmail(), restClient(), clock)
            : new PrivateKeyJwtSigner(properties.privateKey());
    }

    /**
     * Always present (it holds no connection and contacts nothing until asked); {@code configured()} is false without a
     * service account key or workload identity. Used by the mail module for the Gmail sender.
     */
    @Bean
    GoogleDelegatedToken googleDelegatedToken(GoogleDirectoryProperties properties, GoogleJwtSigner signer, Clock clock) {
        return new GoogleDelegatedTokens(properties, signer, restClient(), clock);
    }

    private static RestClient restClient() {
        return RestClient.builder()
            .requestFactory(new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()))
            .build();
    }
}
