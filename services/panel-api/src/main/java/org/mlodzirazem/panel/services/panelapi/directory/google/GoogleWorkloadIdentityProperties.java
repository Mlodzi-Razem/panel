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

/**
 * {@code panel.google.workload-identity.*}: keyless access for the Panel service account through Workload Identity
 * Federation. The pod's projected Kubernetes service account token (audience = {@link #audience()}) is exchanged at
 * Google STS for a federated token, which may call IAM Credentials {@code signJwt} on the service account (role
 * Service Account Token Creator granted to the pool principal). Domain-wide delegation stays as it is: the signed
 * assertion still names the delegated user as {@code sub}.
 *
 * @param enabled           use federation instead of {@code panel.google.directory.private-key}
 * @param audience          the provider's full resource name:
 *                          {@code //iam.googleapis.com/projects/<number>/locations/global/workloadIdentityPools/<pool>/providers/<provider>}
 * @param tokenFile         the projected service account token (re-read on every exchange; kubelet rotates it)
 * @param stsUrl            Google Security Token Service endpoint
 * @param iamCredentialsUrl IAM Service Account Credentials API base URL
 */
@ConfigurationProperties("panel.google.workload-identity")
public record GoogleWorkloadIdentityProperties(
    @DefaultValue("false") boolean enabled,
    @DefaultValue("") String audience,
    @DefaultValue("/var/run/secrets/google/token") String tokenFile,
    @DefaultValue("https://sts.googleapis.com/v1/token") String stsUrl,
    @DefaultValue("https://iamcredentials.googleapis.com") String iamCredentialsUrl
) {
    public GoogleWorkloadIdentityProperties {
        audience = audience.strip();
        tokenFile = tokenFile.strip();
    }

    public boolean configured() {
        return enabled && !audience.isBlank() && !tokenFile.isBlank();
    }
}
