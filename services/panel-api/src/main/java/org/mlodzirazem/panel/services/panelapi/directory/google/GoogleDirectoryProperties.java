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

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;
import java.util.Locale;

@ConfigurationProperties("panel.google.directory")
public record GoogleDirectoryProperties(
    @DefaultValue("false") boolean enabled,
    @DefaultValue("false") boolean writeEnabled,
    @DefaultValue("mlodzirazem.org") String workspaceDomain,
    @DefaultValue("my_customer") String customer,
    @DefaultValue("") String serviceAccountEmail,
    @DefaultValue("") String privateKey,
    @DefaultValue("") String delegatedAdmin,
    @DefaultValue("https://admin.googleapis.com") String apiUrl,
    @DefaultValue("https://oauth2.googleapis.com/token") String tokenUrl,
    @DefaultValue({
        "https://www.googleapis.com/auth/admin.directory.user",
        "https://www.googleapis.com/auth/admin.directory.group",
        "https://www.googleapis.com/auth/admin.directory.group.member"
    }) List<String> scopes
) {
    public GoogleDirectoryProperties {
        workspaceDomain = workspaceDomain.strip().toLowerCase(Locale.ROOT);
        customer = customer.strip();
        serviceAccountEmail = serviceAccountEmail.strip();
        delegatedAdmin = delegatedAdmin.strip();
    }

    public boolean configured() {
        return !serviceAccountEmail.isBlank() && !privateKey.isBlank() && !delegatedAdmin.isBlank();
    }

    @Override
    public String toString() {
        return "GoogleDirectoryProperties[enabled=" + enabled + ", writeEnabled=" + writeEnabled
            + ", workspaceDomain=" + workspaceDomain + ", privateKey=" + (privateKey.isBlank() ? "<unset>" : "<set>") + ']';
    }
}
