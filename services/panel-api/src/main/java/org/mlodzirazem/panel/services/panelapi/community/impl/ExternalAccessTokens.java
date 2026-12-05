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

package org.mlodzirazem.panel.services.panelapi.community.impl;

import org.mlodzirazem.panel.services.panelapi.community.CommunityBackendException;
import org.mlodzirazem.panel.services.panelapi.directory.api.GoogleDelegatedToken;
import org.mlodzirazem.panel.services.panelapi.directory.api.GoogleServiceToken;

import java.util.function.Function;

final class ExternalAccessTokens implements AccessTokenSource {
    private final Function<String, String> source;
    private final boolean delegated;

    private ExternalAccessTokens(Function<String, String> source, boolean delegated) {
        this.source = source;
        this.delegated = delegated;
    }

    static ExternalAccessTokens application(GoogleServiceToken token) {
        return new ExternalAccessTokens(token::bearer, false);
    }

    static ExternalAccessTokens delegated(GoogleDelegatedToken token, String user) {
        return new ExternalAccessTokens(scope -> token.bearer(user, scope), true);
    }

    @Override
    public String bearer(String scopes) {
        try {
            return source.apply(scopes);
        } catch (IllegalStateException e) {
            throw new CommunityBackendException("TOKEN_FAILED", e);
        }
    }

    @Override
    public boolean delegated() {
        return delegated;
    }
}
