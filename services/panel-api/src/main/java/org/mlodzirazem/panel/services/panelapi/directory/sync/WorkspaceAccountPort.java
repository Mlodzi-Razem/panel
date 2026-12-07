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

public interface WorkspaceAccountPort {
    enum Mode {
        DISABLED,
        DRY_RUN,
        LIVE
    }

    record RemoteAccount(String id, String address, @Nullable String memberNumber) {
        @Override
        public String toString() {
            return "RemoteAccount[redacted]";
        }
    }

    record NewAccount(String address, String givenName, String familyName, String memberNumber, String orgUnitPath,
                      String password) {
        @Override
        public String toString() {
            return "NewAccount[redacted]";
        }
    }

    Mode mode();

    String domain();

    Optional<RemoteAccount> find(String address) throws AccountFailure;

    boolean addressTaken(String address) throws AccountFailure;

    RemoteAccount create(NewAccount account) throws AccountFailure;

    void setPassword(String address, String password) throws AccountFailure;

    class AccountFailure extends RuntimeException {
        private final String code;

        public AccountFailure(String code) {
            super(code);
            this.code = code;
        }

        public String code() {
            return code;
        }
    }
}
