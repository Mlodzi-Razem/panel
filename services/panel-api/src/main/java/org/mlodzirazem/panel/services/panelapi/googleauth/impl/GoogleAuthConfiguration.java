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

package org.mlodzirazem.panel.services.panelapi.googleauth.impl;

import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GoogleOAuthProperties.class)
class GoogleAuthConfiguration {
    @Bean
    DefaultGoogleUserTokens googleUserTokens(
        GoogleOAuthProperties properties,
        GrantStore store,
        AuditLog auditLog,
        PlatformTransactionManager transactionManager,
        Clock clock,
        ApplicationEventPublisher events,
        @Value("${panel.identity.google.client-id:}") String clientId
    ) {
        if (properties.enabled() && clientId.isBlank()) {
            throw new IllegalStateException("panel.identity.google.client-id is required when panel.google-oauth.enabled is true");
        }

        TokenCipher cipher = new TokenCipher(
            GoogleOAuthProperties.decodedKeys(properties.tokenKeys()), properties.currentKeyVersion());

        return new DefaultGoogleUserTokens(properties.enabled(), store, cipher,
            new GoogleTokenEndpoint(properties, clientId.strip()), auditLog,
            new TransactionTemplate(transactionManager), clock, events);
    }
}
