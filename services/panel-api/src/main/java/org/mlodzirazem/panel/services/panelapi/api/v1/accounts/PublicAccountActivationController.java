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

package org.mlodzirazem.panel.services.panelapi.api.v1.accounts;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.accounts.WorkspaceAccountException;
import org.mlodzirazem.panel.services.panelapi.accounts.WorkspaceAccountService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class PublicAccountActivationController {
    private final WorkspaceAccountService accounts;

    public record ActivationResponse(String address) {
    }

    public record ActivationRequest(@Nullable String password) {
        @Override
        public String toString() {
            return "ActivationRequest[redacted]";
        }
    }

    @GetMapping("/public/account-activation/{token}")
    public ActivationResponse offer(@PathVariable("token") String token) {
        return accounts.offer(token).map(o -> new ActivationResponse(o.address()))
            .orElseThrow(() -> new WorkspaceAccountException(WorkspaceAccountException.Kind.NOT_FOUND, "TOKEN_INVALID"));
    }

    @PostMapping("/public/account-activation/{token}")
    public ActivationResponse activate(@PathVariable("token") String token, @RequestBody ActivationRequest request) {
        return new ActivationResponse(accounts.activate(token, request.password() == null ? "" : request.password()).address());
    }
}
