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

package org.mlodzirazem.panel.services.panelapi.directory.sync;

import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;

/**
 * Reconciles named Google groups with the mandates of the register (the Panel is the source of truth). The
 * implementation sits behind the existing flags: with the directory or the group sync switched off nothing of Google
 * is contacted and the port only reports what the Panel would keep in each group ({@link Mode#DISABLED}).
 */
public interface GroupSyncPort {
    enum Mode {
        /** The Google directory or the group sync is off: the Panel's side only, nothing compared. */
        DISABLED,
        /** Compared with Google, nothing changed (dry-run flag or Google writes off). */
        DRY_RUN,
        /** Changes are applied. */
        LIVE
    }

    Mode mode();

    /**
     * The differences for these groups. In {@link Mode#DISABLED} every group lists the whole desired membership in
     * {@code toAdd} and {@link GroupChange#compared()} is false. Members are addresses: keep the result in memory.
     */
    Plan plan(Collection<String> groups);

    /** Plans and, in {@link Mode#LIVE}, applies the plan to these groups only. */
    Outcome apply(Collection<String> groups) throws GroupSyncException;

    record GroupChange(String group, boolean missing, boolean compared, int desiredCount, List<String> toAdd, List<String> toRemove) {
        @Override
        public String toString() {
            return "GroupChange[" + group + ", missing=" + missing + ", desired=" + desiredCount + ", add=" + toAdd.size()
                + ", remove=" + toRemove.size() + ']';
        }
    }

    record Plan(Mode mode, List<GroupChange> groups) {
        public int plannedChanges() {
            return groups.stream().filter(GroupChange::compared).mapToInt(g -> g.toAdd().size() + g.toRemove().size()).sum();
        }

        public int missingGroups() {
            return (int) groups.stream().filter(GroupChange::missing).count();
        }
    }

    record Outcome(Plan plan, int applied, @Nullable String refusal) {
    }

    /** A failed Google call; only a code, never Google's text. */
    class GroupSyncException extends RuntimeException {
        private final String code;

        public GroupSyncException(String code) {
            super(code);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }
}
