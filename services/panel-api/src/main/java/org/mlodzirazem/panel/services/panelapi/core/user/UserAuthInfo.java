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

package org.mlodzirazem.panel.services.panelapi.core.user;

import org.jspecify.annotations.Nullable;

public record UserAuthInfo(
    String userId,

    @Nullable
    String email,

    @Nullable
    String name,

    IdentityProvider provider,

    @Nullable
    String verifiedEmail
) {
    public UserAuthInfo(String userId, @Nullable String email, @Nullable String name, IdentityProvider provider) {
        this(userId, email, name, provider, null);
    }

    public UserAuthInfo(String userId, @Nullable String email, @Nullable String name) {
        this(userId, email, name, IdentityProvider.GOOGLE);
    }

    @Override
    public String toString() {
        return "UserAuthInfo[userId=" + userId + ", email=" + email + ", name=" + name + ", provider=" + provider + ']';
    }
}
