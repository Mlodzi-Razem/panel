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

package org.mlodzirazem.panel.services.panelapi.accounts.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mlodzirazem.panel.services.panelapi.accounts.WorkspaceAccountService;
import org.mlodzirazem.panel.services.panelapi.members.MemberAdmitted;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
class WorkspaceAccountListener {
    private final WorkspaceAccountService accounts;

    @Async
    @TransactionalEventListener(fallbackExecution = true)
    void onAdmitted(MemberAdmitted event) {
        try {
            accounts.provisionAfterAdmission(event.memberId());
        } catch (RuntimeException e) {
            log.warn("workspace account for member {} failed: {}", event.memberId(), e.getClass().getSimpleName());
        }
    }
}
