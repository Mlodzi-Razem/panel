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

import java.util.List;

/**
 * The outcome of one reconciliation. The differences name members by address, so the report stays in memory with its
 * caller: {@link #toString()} and the log carry counts and group addresses only.
 *
 * @param dryRun  nothing was changed because the run was a dry run (or the plan was refused)
 * @param applied additions and removals actually performed
 * @param refusal why a non-dry run applied nothing, or null
 */
public record GroupSyncReport(List<GroupDiff> groups, boolean dryRun, int applied, String refusal) {
    /** One group's differences; {@code missing}: the group does not exist in Google (nothing is created). */
    public record GroupDiff(String group, boolean missing, List<String> toAdd, List<String> toRemove) {
        public boolean changed() {
            return !toAdd.isEmpty() || !toRemove.isEmpty();
        }

        @Override
        public String toString() {
            return "GroupDiff[" + group + ", missing=" + missing + ", add=" + toAdd.size() + ", remove=" + toRemove.size() + ']';
        }
    }

    public int plannedChanges() {
        return groups.stream().mapToInt(g -> g.toAdd().size() + g.toRemove().size()).sum();
    }

    public int missingGroups() {
        return (int) groups.stream().filter(GroupDiff::missing).count();
    }

    @Override
    public String toString() {
        return "GroupSyncReport[groups=" + groups.size() + ", planned=" + plannedChanges() + ", missing=" + missingGroups()
            + ", dryRun=" + dryRun + ", applied=" + applied + ", refusal=" + refusal + ']';
    }
}
