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

public record GroupSyncReport(List<GroupDiff> groups, boolean dryRun, int applied, String refusal) {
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
