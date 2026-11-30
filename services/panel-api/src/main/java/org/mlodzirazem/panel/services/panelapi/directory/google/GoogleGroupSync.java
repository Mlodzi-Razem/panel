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

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.directory.google.GroupSyncReport.GroupDiff;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Reconciles the plain MEMBER entries of the Google groups with the active mandates of the register (the Panel is the
 * source of truth). Exists only when both {@code panel.google.directory.enabled} and
 * {@code panel.google.group-sync.enabled} are true. A group that Google does not have is reported and skipped, never
 * created; OWNER and MANAGER entries and the configured ignored addresses are never touched; removals need
 * {@code removals-enabled}; a plan beyond {@code max-changes} is refused whole. Google Chat spaces follow their groups
 * (a space lists the group as a member); space managers are per person and are not handled here.
 */
@Slf4j
@Component
@EnableConfigurationProperties(GroupSyncProperties.class)
@ConditionalOnProperty(name = {"panel.google.directory.enabled", "panel.google.group-sync.enabled"}, havingValue = "true")
public class GoogleGroupSync {
    private static final Set<String> PROTECTED_ROLES = Set.of("OWNER", "MANAGER");

    private final GoogleDirectoryClient client;
    private final GroupMembershipSource source;
    private final GroupSyncProperties properties;
    private final Clock clock;

    GoogleGroupSync(GoogleDirectoryClient client, GroupMembershipSource source, GroupSyncProperties properties, Clock clock) {
        this.client = client;
        this.source = source;
        this.properties = properties;
        this.clock = clock;
    }

    /** The differences between the register and Google, without changing anything. */
    public GroupSyncReport plan() {
        return plan(null);
    }

    /** The same for the named groups only (one organ), or for all when {@code only} is null. */
    public GroupSyncReport plan(@Nullable Collection<String> only) {
        Map<String, Set<String>> desired = new java.util.LinkedHashMap<>(source.desiredMembership(LocalDate.now(clock)));

        if (only != null) {
            Set<String> wanted = new TreeSet<>();
            only.forEach(g -> wanted.add(g.strip().toLowerCase(java.util.Locale.ROOT)));
            desired.keySet().retainAll(wanted);
            wanted.forEach(g -> desired.putIfAbsent(g, new java.util.LinkedHashSet<>()));
        }

        List<GroupDiff> diffs = new ArrayList<>();

        for (Map.Entry<String, Set<String>> entry : new TreeSet<>(desired.keySet()).stream()
                                                                     .map(g -> Map.entry(g, desired.get(g))).toList()) {
            String group = entry.getKey();

            if (!group.endsWith("@" + properties.groupDomain())) {
                continue;
            }

            if (!client.groupExists(group)) {
                diffs.add(new GroupDiff(group, true, List.of(), List.of()));
                continue;
            }

            Set<String> current = new TreeSet<>();
            for (GoogleDirectoryClient.GroupMember member : client.listGroupMembers(group)) {
                if (!PROTECTED_ROLES.contains(member.role()) && "USER".equals(member.type())) {
                    current.add(member.email());
                }
            }

            Set<String> wanted = new TreeSet<>(entry.getValue());
            properties.ignoredMembers().forEach(wanted::remove);

            List<String> toAdd = wanted.stream().filter(e -> !current.contains(e)).toList();
            List<String> toRemove = current.stream()
                                           .filter(e -> !wanted.contains(e) && !properties.ignoredMembers().contains(e))
                                           .toList();
            diffs.add(new GroupDiff(group, false, toAdd, toRemove));
        }

        return new GroupSyncReport(List.copyOf(diffs), true, 0, null);
    }

    /** Plans and, unless this is a dry run, applies additions (and removals when enabled). */
    public GroupSyncReport run() {
        return run(null);
    }

    /** The same for the named groups only (one organ), or for all when {@code only} is null. */
    public GroupSyncReport run(@Nullable Collection<String> only) {
        GroupSyncReport plan = plan(only);

        if (properties.dryRun()) {
            return plan;
        }

        if (plan.plannedChanges() > properties.maxChanges()) {
            return new GroupSyncReport(plan.groups(), false, 0, "TOO_MANY_CHANGES");
        }

        int applied = 0;

        for (GroupDiff diff : plan.groups()) {
            for (String email : diff.toAdd()) {
                client.addGroupMember(diff.group(), email);
                applied++;
            }

            if (properties.removalsEnabled()) {
                for (String email : diff.toRemove()) {
                    client.removeGroupMember(diff.group(), email);
                    applied++;
                }
            }
        }

        return new GroupSyncReport(plan.groups(), false, applied, null);
    }

    @Scheduled(cron = "${panel.google.group-sync.cron:0 15 * * * *}", zone = "UTC")
    void scheduled() {
        try {
            GroupSyncReport report = run();
            log.info("Google group sync: {}", report);
            report.groups().stream().filter(GroupDiff::changed).forEach(diff -> log.info("  {}", diff));
        } catch (GoogleDirectoryException e) {
            log.warn("Google group sync failed: {}", e.code());
        }
    }
}
