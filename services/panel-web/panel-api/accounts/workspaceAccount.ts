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

import * as z from "zod";
import {apiCall} from "@/panel-api/members/client";
import {ApiResult} from "@/panel-api/members/types";

export const workspaceAccountSchema = z.object({
    state: z.enum(["PENDING", "CREATED", "ACTIVATED", "FAILED"]),
    address: z.string().nullish(),
    activatedAt: z.string().nullish(),
    invitationExpiresAt: z.string().nullish(),
    errorCode: z.string().nullish(),
});
export type WorkspaceAccount = z.infer<typeof workspaceAccountSchema>;

export const workspaceInvitationSchema = z.object({
    dispatch: z.string(),
    expiresAt: z.string(),
});
export type WorkspaceInvitation = z.infer<typeof workspaceInvitationSchema>;

export function getWorkspaceAccount(memberId: number): Promise<ApiResult<WorkspaceAccount>> {
    return apiCall({method: "GET", path: `/members/${memberId}/workspace-account`}, workspaceAccountSchema);
}

export function resendWorkspaceInvitation(memberId: number): Promise<ApiResult<WorkspaceInvitation>> {
    return apiCall({method: "POST", path: `/members/${memberId}/workspace-account/invitation`, body: {}},
        workspaceInvitationSchema);
}
