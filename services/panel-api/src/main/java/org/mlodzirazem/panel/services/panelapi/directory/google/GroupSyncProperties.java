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
 * {@code panel.google.group-sync.*}: mandate-to-group reconciliation. Off by default, and when switched on it still
 * only <em>reports</em> differences until {@code dry-run} is set to false <em>and</em> the directory client has
 * {@code write-enabled}. The Panel is the source of truth for plain MEMBER entries of the groups that bodies name in
 * {@code bodies.email}; owners and managers are never touched.
 *
 * @param enabled         schedules and exposes the reconciliation
 * @param dryRun          compute and report the differences, change nothing
 * @param removalsEnabled also remove members the Panel does not list; while off, only additions are applied
 * @param maxChanges      a run whose plan exceeds this many changes applies nothing (guards against a bad source)
 * @param ignoredMembers  addresses never added or removed (break-glass and service addresses)
 * @param groupDomain     only groups of this domain are managed
 */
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
