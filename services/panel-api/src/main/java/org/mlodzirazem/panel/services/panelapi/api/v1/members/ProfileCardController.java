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

package org.mlodzirazem.panel.services.panelapi.api.v1.members;

import lombok.RequiredArgsConstructor;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.Caller;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.CallerResolver;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.members.MemberService;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.profilecard.ProfileCard;
import org.mlodzirazem.panel.services.panelapi.profilecard.ProfileCardService;
import org.mlodzirazem.panel.services.panelapi.profilecard.ProfileSyncService;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The business card of a member and the manual trigger of its mirror in Google. */
@RestController
@RequestMapping("/members")
@RequiredArgsConstructor
public class ProfileCardController {
    private final CallerResolver callers;
    private final MemberService memberService;
    private final MemberViews views;
    private final ProfileCardService cards;
    private final ProfileSyncService sync;

    public record SyncResponse(String mode, String state, List<String> fields, String code) {
    }

    public record ReconcileResponse(String mode, int members, int changed, int failed) {
    }

    @GetMapping("/me/card")
    @Transactional(readOnly = true)
    public ProfileCard own() {
        return cards.card(callers.require().id());
    }

    /** Same visibility as the member's record: whoever may read the member's data may see the card. */
    @GetMapping("/{id}/card")
    @Transactional(readOnly = true)
    public ProfileCard of(@PathVariable("id") long id) {
        Caller caller = callers.require();

        if (caller.id() != id) {
            TMember member = memberService.get(id);

            if (!views.visibility(caller, member, false).canRead()) {
                throw new ForbiddenException("No permission to read this member");
            }
        }

        return cards.card(id);
    }

    @PostMapping("/{id}/profile-sync")
    public SyncResponse syncOne(@PathVariable("id") long id) {
        callers.requireOrgansAdmin();
        ProfileSyncService.Outcome outcome = sync.sync(id);

        return new SyncResponse(sync.mode().name(), outcome.state().name(), outcome.fields(), outcome.code());
    }

    @PostMapping("/profile-sync")
    public ReconcileResponse syncAll() {
        callers.requireOrgansAdmin();
        ProfileSyncService.ReconcileReport report = sync.reconcileAll();

        return new ReconcileResponse(sync.mode().name(), report.members(), report.changed(), report.failed());
    }
}
