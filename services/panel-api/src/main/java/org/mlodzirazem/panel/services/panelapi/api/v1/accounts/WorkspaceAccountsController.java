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
import org.mlodzirazem.panel.services.panelapi.accounts.WorkspaceAccountException;
import org.mlodzirazem.panel.services.panelapi.accounts.WorkspaceAccountService;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.CallerResolver;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequiredArgsConstructor
public class WorkspaceAccountsController {
    private final CallerResolver callers;
    private final WorkspaceAccountService accounts;

    public record AccountResponse(String state, String address, Instant activatedAt, Instant invitationExpiresAt,
                                  String errorCode) {
    }

    public record InvitationResponse(String dispatch, Instant expiresAt) {
    }

    @GetMapping("/members/{memberId}/workspace-account")
    public AccountResponse account(@PathVariable("memberId") long memberId) {
        long caller = callers.require().id();
        WorkspaceAccountService.AccountView view = accounts.find(memberId, caller)
            .orElseThrow(() -> new WorkspaceAccountException(WorkspaceAccountException.Kind.NOT_FOUND, "ACCOUNT_NOT_FOUND"));

        return new AccountResponse(view.state(), view.address(), view.activatedAt(), view.invitationExpiresAt(),
            view.errorCode());
    }

    @PostMapping("/members/{memberId}/workspace-account/invitation")
    @ResponseStatus(HttpStatus.CREATED)
    public InvitationResponse resend(@PathVariable("memberId") long memberId) {
        long caller = callers.require().id();
        WorkspaceAccountService.Invitation invitation = accounts.resendInvitation(memberId, caller);

        return new InvitationResponse(invitation.dispatch(), invitation.expiresAt());
    }
}
