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

package org.mlodzirazem.panel.services.panelapi.api.v1.me;

import lombok.RequiredArgsConstructor;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.ApiException;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.Caller;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.CallerResolver;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.core.user.IdentityProvider;
import org.mlodzirazem.panel.services.panelapi.core.user.UserAuthInfo;
import org.mlodzirazem.panel.services.panelapi.core.user.UserAuthInfoResolver;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleGrants;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleScopes;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

@RestController
@RequestMapping("/me/google-grant")
@RequiredArgsConstructor
public class GoogleGrantController {
    private final CallerResolver callers;
    private final UserAuthInfoResolver userAuthInfo;
    private final GoogleGrants grants;

    @GetMapping
    public GoogleGrantResponse get() {
        Caller caller = callers.require();

        return GoogleGrantResponse.of(grants.view(caller.id()));
    }

    @PutMapping
    public GoogleGrantResponse put(@RequestBody GoogleGrantRequest request) {
        requireEnabled();
        Caller caller = callers.require();
        UserAuthInfo info = userAuthInfo.resolve().orElseThrow(ApiException::notLinked);
        String verified = info.verifiedEmail();

        if (info.provider() != IdentityProvider.GOOGLE || verified == null || verified.isBlank()
            || !ownsAddress(caller.member(), verified)) {
            throw new ForbiddenException("GOOGLE_IDENTITY_UNVERIFIED",
                "A verified Google ID token of this member is required");
        }

        String refreshToken = request.refreshToken();

        if (refreshToken == null || refreshToken.isBlank()) {
            throw ApiException.badRequest("REFRESH_TOKEN_REQUIRED", "refreshToken is required", List.of("refreshToken"));
        }

        Set<String> scopes = new TreeSet<>();

        if (request.scopes() != null) {
            request.scopes().stream().filter(GoogleScopes.PANEL::contains).forEach(scopes::add);
        }

        return grants.connect(caller.id(), info.userId(), verified.strip().toLowerCase(Locale.ROOT),
                         refreshToken.strip(), scopes)
                     .map(GoogleGrantResponse::of)
                     .orElseThrow(() -> ApiException.badRequest("GOOGLE_GRANT_INVALID",
                         "Google did not accept the refresh token", List.of("refreshToken")));
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete() {
        Caller caller = callers.require();
        grants.revoke(caller.id());
    }

    private void requireEnabled() {
        if (!grants.enabled()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "GOOGLE_GRANT_DISABLED", "Google authorization is disabled",
                List.of());
        }
    }

    private static boolean ownsAddress(TMember member, String address) {
        String normalized = address.strip().toLowerCase(Locale.ROOT);

        if (member.getDomainEmail() != null && member.getDomainEmail().strip().toLowerCase(Locale.ROOT).equals(normalized)) {
            return true;
        }

        return member.getDomainEmailAliases().stream()
                     .anyMatch(alias -> alias.strip().toLowerCase(Locale.ROOT).equals(normalized));
    }
}
