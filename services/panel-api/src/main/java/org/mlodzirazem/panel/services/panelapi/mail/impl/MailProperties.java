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

package org.mlodzirazem.panel.services.panelapi.mail.impl;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

import java.util.List;
import java.util.Locale;

@ConfigurationProperties("panel.mail")
public record MailProperties(
    boolean enabled,
    @Nullable String provider,
    @Nullable String sender,
    String allowedSenderDomain,
    List<String> internalDomains,
    Integer dailyExternalLimit
) {
    public static final String PROVIDER_GRAPH = "graph";
    public static final String PROVIDER_GMAIL = "gmail";
    public static final String DEFAULT_DOMAIN = "mlodzirazem.org";
    public static final int DEFAULT_DAILY_EXTERNAL_LIMIT = 300;

    public MailProperties(boolean enabled, @Nullable String sender, String allowedSenderDomain,
                          List<String> internalDomains, Integer dailyExternalLimit) {
        this(enabled, null, sender, allowedSenderDomain, internalDomains, dailyExternalLimit);
    }

    @ConstructorBinding
    public MailProperties {
        provider = blank(provider) ? PROVIDER_GRAPH : provider.strip().toLowerCase(Locale.ROOT);
        if (!provider.equals(PROVIDER_GRAPH) && !provider.equals(PROVIDER_GMAIL)) {
            throw new IllegalArgumentException("panel.mail.provider must be graph or gmail");
        }
        sender = blank(sender) ? null : sender.strip();
        allowedSenderDomain = blank(allowedSenderDomain)
            ? DEFAULT_DOMAIN
            : allowedSenderDomain.strip().toLowerCase(Locale.ROOT);
        internalDomains = internalDomains == null || internalDomains.isEmpty()
            ? List.of(DEFAULT_DOMAIN)
            : internalDomains.stream().filter(d -> !blank(d)).map(d -> d.strip().toLowerCase(Locale.ROOT)).toList();
        dailyExternalLimit = dailyExternalLimit == null || dailyExternalLimit < 0
            ? DEFAULT_DAILY_EXTERNAL_LIMIT
            : dailyExternalLimit;
    }

    private static boolean blank(@Nullable String value) {
        return value == null || value.isBlank();
    }
}
