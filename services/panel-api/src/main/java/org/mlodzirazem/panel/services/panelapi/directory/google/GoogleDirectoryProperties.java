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

/**
 * {@code panel.google.directory.*}: the Admin SDK Directory adapter for the association's Google Workspace. Off unless
 * {@link #enabled()}; nothing here is read when it is off, so a deployment without Google secrets starts as before.
 *
 * <p>Access is a service account with domain-wide delegation: the account signs a JWT (RS256) that names
 * {@link #delegatedAdmin()} as {@code sub}; the delegated admin should be a dedicated custom-role administrator, not a
 * super admin. The private key comes only from a Kubernetes Secret (env {@code PANEL_GOOGLE_SERVICE_ACCOUNT_KEY}) and
 * never appears in {@link #toString()} or logs.
 *
 * @param enabled        master switch: no token request and no Directory call without it
 * @param writeEnabled   additionally required for every write (user patch, alias, group member add/remove)
 * @param workspaceDomain the primary domain; addresses outside it are refused
 * @param customer       the Directory {@code customer} id, {@code my_customer} for the delegated admin's own account
 * @param serviceAccountEmail the service account's e-mail ({@code iss} of the assertion)
 * @param privateKey     the service account's private key, PKCS#8 PEM
 * @param delegatedAdmin the administrator the service account acts as
 * @param apiUrl         Admin SDK base URL
 * @param tokenUrl       OAuth token endpoint
 * @param scopes         requested scopes; the defaults cover users and groups, nothing wider
 */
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

    /** Service account, key and delegated admin are all present (the key-based setup; see GoogleWorkloadIdentityProperties). */
    public boolean configured() {
        return !serviceAccountEmail.isBlank() && !privateKey.isBlank() && !delegatedAdmin.isBlank();
    }

    @Override
    public String toString() {
        return "GoogleDirectoryProperties[enabled=" + enabled + ", writeEnabled=" + writeEnabled
            + ", workspaceDomain=" + workspaceDomain + ", privateKey=" + (privateKey.isBlank() ? "<unset>" : "<set>") + ']';
    }
}
