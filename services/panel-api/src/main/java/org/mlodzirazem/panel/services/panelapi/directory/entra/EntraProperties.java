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

package org.mlodzirazem.panel.services.panelapi.directory.entra;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Optional;

@ConfigurationProperties("panel.entra")
public record EntraProperties(
    @Nullable String tenantId,
    @Nullable String clientId,
    @Nullable String clientSecret,
    @Nullable String clientCertificate,
    @Nullable String clientCertificateKey,
    @Nullable String authorityUrl,
    @Nullable String graphUrl
) {
    public EntraProperties {
        authorityUrl = blank(authorityUrl) ? "https://login.microsoftonline.com" : authorityUrl;
        graphUrl = blank(graphUrl) ? "https://graph.microsoft.com" : graphUrl;
    }

    public boolean configured() {
        return !blank(tenantId) && !blank(clientId) && (usesSecretCredential() || usesCertificateCredential());
    }

    public boolean usesSecretCredential() {
        return !blank(clientSecret);
    }

    public boolean usesCertificateCredential() {
        return !blank(clientCertificate) && !blank(clientCertificateKey);
    }

    public boolean hasIncompleteCertificateCredential() {
        return blank(clientCertificate) != blank(clientCertificateKey);
    }

    public Optional<String> missingCertificateCredentialKey() {
        if (!hasIncompleteCertificateCredential()) {
            return Optional.empty();
        }

        return blank(clientCertificate)
            ? Optional.of("panel.entra.client-certificate")
            : Optional.of("panel.entra.client-certificate-key");
    }

    @Override
    public String toString() {
        return "EntraProperties[tenantId=" + tenantId
            + ", clientId=" + clientId
            + ", clientSecret=" + (usesSecretCredential() ? "<set>" : "<unset>")
            + ", clientCertificate=" + (blank(clientCertificate) ? "<unset>" : "<set>")
            + ", clientCertificateKey=" + (blank(clientCertificateKey) ? "<unset>" : "<set>")
            + ", authorityUrl=" + authorityUrl
            + ", graphUrl=" + graphUrl
            + ']';
    }

    private static boolean blank(@Nullable String value) {
        return value == null || value.isBlank();
    }
}
