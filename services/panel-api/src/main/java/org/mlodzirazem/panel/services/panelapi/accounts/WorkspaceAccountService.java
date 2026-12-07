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

package org.mlodzirazem.panel.services.panelapi.accounts;

import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.Optional;

public interface WorkspaceAccountService {
    String STATE_PENDING = "PENDING";
    String STATE_CREATED = "CREATED";
    String STATE_ACTIVATED = "ACTIVATED";
    String STATE_FAILED = "FAILED";

    record AccountView(String state, @Nullable String address, @Nullable Instant activatedAt,
                       @Nullable Instant invitationExpiresAt, @Nullable String errorCode) {
        @Override
        public String toString() {
            return "AccountView[state=" + state + ']';
        }
    }

    record Invitation(String dispatch, Instant expiresAt) {
    }

    record ActivationOffer(String address) {
        @Override
        public String toString() {
            return "ActivationOffer[redacted]";
        }
    }

    void provisionAfterAdmission(long memberId);

    int retryDue();

    Optional<AccountView> find(long memberId, long actorMemberId);

    Invitation resendInvitation(long memberId, long actorMemberId);

    Optional<ActivationOffer> offer(String token);

    ActivationOffer activate(String token, String password);
}
