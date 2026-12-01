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
import { apiCall } from "@/panel-api/members/client";
import { ApiResult } from "@/panel-api/members/types";

/** The business card of a member: what the Panel also mirrors into Google. No phone number, no private address. */
export const profileCardSchema = z.object({
    memberId: z.number(),
    displayName: z.string(),
    pronouns: z.string().nullish(),
    memberNumber: z.string().nullish(),
    email: z.string().nullish(),
    district: z.object({id: z.number(), name: z.string()}).nullish(),
    office: z.object({buildingId: z.string(), name: z.string()}).nullish(),
    functions: z.array(z.object({
        bodyId: z.number(),
        bodyName: z.string(),
        functionName: z.string(),
        validFrom: z.string(),
        validTo: z.string().nullish(),
    })).default([]),
    title: z.string(),
    photoUrl: z.string().nullish(),
});

export type ProfileCard = z.infer<typeof profileCardSchema>;

export function getOwnCard(): Promise<ApiResult<ProfileCard>> {
    return apiCall({method: 'GET', path: '/members/me/card'}, profileCardSchema);
}

export function getMemberCard(id: number): Promise<ApiResult<ProfileCard>> {
    return apiCall({method: 'GET', path: `/members/${id}/card`}, profileCardSchema);
}
