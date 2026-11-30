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

package org.mlodzirazem.panel.services.panelapi.directory.google;

import org.mlodzirazem.panel.services.panelapi.directory.google.GroupSyncReport.GroupDiff;
import org.mlodzirazem.panel.services.panelapi.directory.sync.GroupSyncPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Always present; delegates to {@link GoogleGroupSync} when that exists (directory and group sync enabled) and
 * otherwise reports only the Panel's side, so an organ page can show "what would be kept in the group" before anything
 * is switched on.
 */
@Component
@EnableConfigurationProperties({GroupSyncProperties.class, GoogleDirectoryProperties.class})
class DirectoryGroupSyncAdapter implements GroupSyncPort {
    private final ObjectProvider<GoogleGroupSync> sync;
    private final GroupMembershipSource source;
    private final GroupSyncProperties properties;
    private final GoogleDirectoryProperties directory;
    private final Clock clock;

    DirectoryGroupSyncAdapter(
        ObjectProvider<GoogleGroupSync> sync,
        GroupMembershipSource source,
        GroupSyncProperties properties,
        GoogleDirectoryProperties directory,
        Clock clock
    ) {
        this.sync = sync;
        this.source = source;
        this.properties = properties;
        this.directory = directory;
        this.clock = clock;
    }

    @Override
    public Mode mode() {
        if (sync.getIfAvailable() == null) {
            return Mode.DISABLED;
        }

        return properties.dryRun() || !directory.writeEnabled() ? Mode.DRY_RUN : Mode.LIVE;
    }

    @Override
    public Plan plan(Collection<String> groups) {
        GoogleGroupSync google = sync.getIfAvailable();
        Set<String> wanted = normalise(groups);

        if (google == null) {
            return new Plan(Mode.DISABLED, panelSide(wanted));
        }

        try {
            return new Plan(mode(), convert(google.plan(wanted)));
        } catch (GoogleDirectoryException e) {
            throw new GroupSyncException(e.code().name());
        }
    }

    @Override
    public Outcome apply(Collection<String> groups) {
        GoogleGroupSync google = sync.getIfAvailable();
        Set<String> wanted = normalise(groups);

        if (google == null) {
            return new Outcome(new Plan(Mode.DISABLED, panelSide(wanted)), 0, null);
        }

        try {
            GroupSyncReport report = google.run(wanted);

            return new Outcome(new Plan(mode(), convert(report)), report.applied(), report.refusal());
        } catch (GoogleDirectoryException e) {
            throw new GroupSyncException(e.code().name());
        }
    }

    private List<GroupChange> panelSide(Set<String> wanted) {
        Map<String, Set<String>> desired = source.desiredMembership(LocalDate.now(clock));
        List<GroupChange> changes = new ArrayList<>();

        for (String group : wanted) {
            Set<String> members = new TreeSet<>(desired.getOrDefault(group, Set.of()));
            properties.ignoredMembers().forEach(members::remove);
            changes.add(new GroupChange(group, false, false, members.size(), List.copyOf(members), List.of()));
        }

        return changes;
    }

    private List<GroupChange> convert(GroupSyncReport report) {
        Map<String, Set<String>> desired = source.desiredMembership(LocalDate.now(clock));

        return report.groups().stream().map((GroupDiff d) -> new GroupChange(d.group(), d.missing(), !d.missing(),
            desired.getOrDefault(d.group(), Set.of()).size(), d.toAdd(), d.toRemove())).toList();
    }

    private static Set<String> normalise(Collection<String> groups) {
        Set<String> result = new TreeSet<>();
        groups.forEach(g -> result.add(g.strip().toLowerCase(Locale.ROOT)));

        return result;
    }
}
