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

package org.mlodzirazem.panel.services.panelapi.mailbox;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("panel.mailbox")
public record MailboxProperties(
    boolean enabled,
    @Nullable String imageProxyKey,
    String gmailBaseUrl,
    Integer cacheSeconds
) {
    public static final String DEFAULT_GMAIL_URL = "https://gmail.googleapis.com";
    public static final int MAX_CACHE_SECONDS = 300;

    public MailboxProperties {
        imageProxyKey = imageProxyKey == null || imageProxyKey.isBlank() ? null : imageProxyKey.strip();
        gmailBaseUrl = gmailBaseUrl == null || gmailBaseUrl.isBlank()
            ? DEFAULT_GMAIL_URL
            : gmailBaseUrl.strip().replaceAll("/+$", "");
        cacheSeconds = cacheSeconds == null || cacheSeconds < 0 ? 60 : Math.min(cacheSeconds, MAX_CACHE_SECONDS);
    }
}
