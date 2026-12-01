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

import java.util.Optional;

/**
 * The narrow door through which the Panel mirrors a member's business card (job title, department, office) into the
 * directory. The Panel is the source of truth: what it computes overwrites the directory's values. Implementations
 * never throw anything but {@link ProfileSyncException} (a code, never Google's text).
 */
public interface ProfileSyncPort {
    enum Mode {
        /** The profile sync or the Google directory is off: nothing is compared or written. */
        DISABLED,
        /** Compared with the directory, nothing written (dry-run flag or Google writes off). */
        DRY_RUN,
        /** Changes are applied. */
        LIVE
    }

    /** What the directory holds for one user. */
    record RemoteProfile(String title, String department, @Nullable String buildingId, @Nullable String photoUrl) {
        @Override
        public String toString() {
            return "RemoteProfile[redacted]";
        }
    }

    Mode mode();

    /** The directory's card of the user; empty when the user is unknown there. */
    Optional<RemoteProfile> read(String email) throws ProfileSyncException;

    /**
     * Writes title, department and (when not null) the office; a no-op where the directory already holds it.
     *
     * @return true when something was written
     */
    boolean write(String email, String title, String department, @Nullable String buildingId) throws ProfileSyncException;

    /**
     * Makes the office (building) exist with this name; with {@code apply} false it is only compared.
     *
     * @return true when the building was (or would be) created or renamed
     */
    boolean ensureBuilding(String buildingId, String name, boolean apply) throws ProfileSyncException;

    /** A failed directory call; only a code. */
    class ProfileSyncException extends RuntimeException {
        private final String code;

        public ProfileSyncException(String code) {
            super(code);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }
}
