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

import * as z from "zod";
import { apiCall } from "@/panel-api/members/client";

export const GRANT_STATUSES = ['MISSING', 'CONNECTED', 'REAUTH_REQUIRED', 'REVOKED'] as const;

export const googleGrantSchema = z.object({
    status: z.enum(GRANT_STATUSES),
    scopes: z.array(z.string()),
    grantedAt: z.string().nullish(),
});

export type GoogleGrant = z.infer<typeof googleGrantSchema>;

export const googleGrantGet = () =>
    apiCall({method: 'GET', path: '/me/google-grant'}, googleGrantSchema);

export const googleGrantRevoke = () =>
    apiCall({method: 'DELETE', path: '/me/google-grant'}, z.unknown());
