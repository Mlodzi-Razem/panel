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

package org.mlodzirazem.panel.services.panelapi.finance.ksef;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.regex.Pattern;

/**
 * {@code panel.finance.ksef.*}. Everything is off by default. The access token (or the certificate password) is never
 * written in a file of this repository: the deployment injects it from a Kubernetes secret into the environment
 * variable {@code PANEL_FINANCE_KSEF_TOKEN}. It is kept out of {@link #toString()} so a logged properties object
 * does not leak it.
 */
@ConfigurationProperties("panel.finance.ksef")
public record KsefProperties(
    @DefaultValue("false") boolean enabled,
    @DefaultValue("TEST") KsefEnvironment environment,
    @Nullable String nip,
    @Nullable String token,
    @DefaultValue("false") boolean syncEnabled,
    @DefaultValue("0 30 3 * * *") String syncCron,
    @DefaultValue("35") int syncLookbackDays
) {
    private static final Pattern NIP = Pattern.compile("\\d{10}");

    public KsefProperties {
        nip = nip == null || nip.isBlank() ? null : nip.replaceAll("[\\s-]", "");
        token = token == null || token.isBlank() ? null : token;

        if (enabled && (nip == null || !NIP.matcher(nip).matches())) {
            throw new IllegalArgumentException("panel.finance.ksef.nip must be a 10-digit NIP when KSeF is enabled");
        }

        if (syncLookbackDays < 1 || syncLookbackDays > 366) {
            throw new IllegalArgumentException("panel.finance.ksef.sync-lookback-days must be between 1 and 366");
        }
    }

    @Override
    public String toString() {
        return "KsefProperties[enabled=" + enabled + ", environment=" + environment + ", syncEnabled=" + syncEnabled
            + ", tokenConfigured=" + (token != null) + "]";
    }
}
