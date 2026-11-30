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

package org.mlodzirazem.panel.services.panelapi.bodysync;

import org.mlodzirazem.panel.services.panelapi.directory.sync.GroupSyncPort;

import java.util.List;

/**
 * What the synchronisation would do for one organ, in words a person can read. Members are named (the organ page
 * lists them anyway); addresses are shown only for people Google has and the Panel does not know.
 *
 * @param mode    DISABLED (nothing is compared), DRY_RUN or LIVE
 * @param compared the groups were compared with Google
 */
public record SyncReport(GroupSyncPort.Mode mode, boolean compared, List<GroupLine> groups) {
    /**
     * @param toAdd    names of Panel members that are missing in the group (or all desired members when not compared)
     * @param toRemove addresses in the group that no active mandate justifies
     */
    public record GroupLine(String group, boolean missing, int desiredCount, List<String> toAdd, List<String> toRemove) {
    }
}
