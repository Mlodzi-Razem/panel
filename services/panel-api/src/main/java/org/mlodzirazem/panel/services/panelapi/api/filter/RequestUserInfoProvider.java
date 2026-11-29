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

package org.mlodzirazem.panel.services.panelapi.api.filter;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.api.security.GoogleIdTokenVerifier;
import org.mlodzirazem.panel.services.panelapi.core.user.IdentityProvider;
import org.mlodzirazem.panel.services.panelapi.core.user.UserAuthInfo;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class RequestUserInfoProvider {
    /**
     * Service-token claim carrying the Google ID token panel-web received at sign-in ({@code google} identity mode).
     * It is verified here, independently of the service token's own signature; it lives about an hour, so it only
     * serves the first sign-in link and an expired one is simply ignored.
     */
    public static final String GOOGLE_ID_TOKEN_CLAIM = "idt";

    private final @Nullable GoogleIdTokenVerifier googleVerifier;

    public RequestUserInfoProvider() {
        this.googleVerifier = null;
    }

    @Autowired
    RequestUserInfoProvider(ObjectProvider<GoogleIdTokenVerifier> googleVerifier) {
        this.googleVerifier = googleVerifier.getIfAvailable();
    }

    /**
     * Service-token claim naming the identity provider that signed the user in ({@code google} or {@code entra}).
     */
    public static final String IDENTITY_PROVIDER_CLAIM = "idp";

    public Optional<UserAuthInfo> resolve() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()) {
            return Optional.empty();
        }

        if (!(authentication.getPrincipal() instanceof Jwt jwt)) {
            return Optional.empty();
        }

        String userId = jwt.getSubject();
        if (userId == null || userId.isBlank()) {
            return Optional.empty();
        }

        return IdentityProvider.fromClaim(jwt.getClaimAsString(IDENTITY_PROVIDER_CLAIM))
            .map(provider -> new UserAuthInfo(
                userId,
                jwt.getClaimAsString("email"),
                jwt.getClaimAsString("name"),
                provider,
                verifiedGoogleEmail(jwt, provider, userId)
            ));
    }

    private @Nullable String verifiedGoogleEmail(Jwt jwt, IdentityProvider provider, String userId) {
        if (googleVerifier == null || provider != IdentityProvider.GOOGLE) {
            return null;
        }

        return googleVerifier.verify(jwt.getClaimAsString(GOOGLE_ID_TOKEN_CLAIM), userId)
                             .map(GoogleIdTokenVerifier.Verified::email)
                             .orElse(null);
    }
}
