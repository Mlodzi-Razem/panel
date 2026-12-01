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

@ConfigurationProperties("panel.google.group-sync")
public record GroupSyncProperties(
    @DefaultValue("false") boolean enabled,
    @DefaultValue("true") boolean dryRun,
    @DefaultValue("false") boolean removalsEnabled,
    @DefaultValue("50") int maxChanges,
    @DefaultValue List<String> ignoredMembers,
    @DefaultValue("mlodzirazem.org") String groupDomain
) {
    public GroupSyncProperties {
        ignoredMembers = ignoredMembers.stream().map(s -> s.strip().toLowerCase(Locale.ROOT)).filter(s -> !s.isEmpty()).toList();
        groupDomain = groupDomain.strip().toLowerCase(Locale.ROOT);
    }
}
