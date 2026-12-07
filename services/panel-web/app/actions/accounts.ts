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

"use server";

import {revalidatePath} from "next/cache";
import {denyUnlessSignedIn, fail, idSchema} from "@/app/actions/common";
import {activateAccount, ActivationOutcome} from "@/panel-api/accounts/activation";
import {resendWorkspaceInvitation, WorkspaceInvitation} from "@/panel-api/accounts/workspaceAccount";
import {ActionResult} from "@/panel-api/members/types";

const MAX_TOKEN_LENGTH = 128;
const MAX_PASSWORD_LENGTH = 200;

export async function resendWorkspaceInvitationAction(memberId: number): Promise<ActionResult<WorkspaceInvitation>> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!idSchema.safeParse(memberId).success) {
        return fail({status: 400, code: "INVALID_VALUE", message: "Invalid value"});
    }
    const result = await resendWorkspaceInvitation(memberId);
    if (!result.ok) {
        return {ok: false, error: result.error};
    }
    revalidatePath(`/members/${memberId}`);
    return {ok: true, data: result.data};
}

export async function activateAccountAction(token: string, password: string): Promise<ActivationOutcome> {
    if (typeof token !== "string" || typeof password !== "string"
        || token.length === 0 || token.length > MAX_TOKEN_LENGTH) {
        return {kind: "unavailable"};
    }
    if (password.length > MAX_PASSWORD_LENGTH) {
        return {kind: "invalid"};
    }
    return activateAccount(token, password);
}
