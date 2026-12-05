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
package org.mlodzirazem.panel.services.panelapi.elections.impl.belenios;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(BeleniosProperties.class)
class BeleniosConfiguration {
    @Bean
    @ConditionalOnProperty(name = "panel.elections.belenios.enabled", havingValue = "true")
    BeleniosAdminClient httpBeleniosAdminClient(BeleniosProperties properties) {
        return new HttpBeleniosAdminClient(properties);
    }

    @Bean
    @ConditionalOnProperty(name = "panel.elections.belenios.enabled", havingValue = "false", matchIfMissing = true)
    BeleniosAdminClient disabledBeleniosAdminClient() {
        return DisabledBeleniosAdminClient.create();
    }
}
