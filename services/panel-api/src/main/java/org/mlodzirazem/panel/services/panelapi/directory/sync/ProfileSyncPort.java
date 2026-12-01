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

public interface ProfileSyncPort {
    enum Mode {
        DISABLED,
        DRY_RUN,
        LIVE
    }

    record RemoteProfile(String title, String department, @Nullable String buildingId, @Nullable String photoUrl) {
        @Override
        public String toString() {
            return "RemoteProfile[redacted]";
        }
    }

    Mode mode();

    Optional<RemoteProfile> read(String email) throws ProfileSyncException;

    boolean write(String email, String title, String department, @Nullable String buildingId) throws ProfileSyncException;

    boolean ensureBuilding(String buildingId, String name, boolean apply) throws ProfileSyncException;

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
