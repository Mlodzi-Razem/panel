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

package org.mlodzirazem.panel.services.panelapi.directory.provisioning;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

@ConfigurationProperties("panel.directory.provisioning")
public record ProvisioningProperties(
    @DefaultValue("false") boolean enabled,
    @DefaultValue("false") boolean destructiveEnabled,
    @DefaultValue("mlodzirazem.org") String domain,
    @DefaultValue("PL") String usageLocation,
    @DefaultValue("") String memberLicenseSku,
    @DefaultValue("") String trialLicenseSku,
    @DefaultValue("60m") Duration tapLifetime,
    @DefaultValue("") String membersAdministrativeUnitId,
    @DefaultValue("") String groupAdministrativeUnitId,
    @Nullable List<String> protectedObjectIds,
    @DefaultValue("false") boolean allowFixtureBand,
    @DefaultValue("15s") Duration pollInterval,
    @DefaultValue("10") int batchSize,
    @DefaultValue("10") int maxAttempts,
    @DefaultValue("30s") Duration backoffInitial,
    @DefaultValue("30m") Duration backoffMax,
    @DefaultValue("20m") Duration forbiddenGrace,
    @DefaultValue("7d") Duration maxJobAge,
    @DefaultValue("10") int maxDestructivePerHour,
    @DefaultValue("false") boolean setMail,
    @Nullable Set<String> forbiddenPermissions
) {
    static final Pattern UUID = Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    static final Set<String> DEFAULT_FORBIDDEN = Set.of(
        "User.ReadWrite.All", "Directory.ReadWrite.All", "User.ReadUpdate.All", "User.EnableDisableAccount.All",
        "LicenseAssignment.ReadWrite.All", "GroupMember.ReadWrite.All", "Group.ReadWrite.All",
        "AppRoleAssignment.ReadWrite.All", "Application.ReadWrite.All", "Policy.ReadWrite.AuthenticationMethod",
        "UserAuthenticationMethod.ReadWrite.All", "Organization.ReadWrite.All");

    public ProvisioningProperties {
        protectedObjectIds = protectedObjectIds == null
            ? List.of()
            : protectedObjectIds.stream().map(String::strip).map(String::toLowerCase).filter(s -> !s.isEmpty()).toList();
        Set<String> forbidden = new TreeSet<>(DEFAULT_FORBIDDEN);

        if (forbiddenPermissions != null) {
            forbidden.addAll(forbiddenPermissions);
        }

        forbiddenPermissions = Set.copyOf(forbidden);
        domain = domain.strip().toLowerCase();
        usageLocation = usageLocation.strip().toUpperCase();
        memberLicenseSku = memberLicenseSku.strip();
        trialLicenseSku = trialLicenseSku.strip();
        membersAdministrativeUnitId = membersAdministrativeUnitId.strip();
        groupAdministrativeUnitId = groupAdministrativeUnitId.strip();
    }

    @Override
    public String toString() {
        return "ProvisioningProperties[enabled=" + enabled + ", destructiveEnabled=" + destructiveEnabled + ']';
    }
}
