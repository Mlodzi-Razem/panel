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

import { errorResponse, guard, resultResponse } from "@/panel-api/mailbox/bff";
import { getGoogleGrant, revokeGoogleGrant } from "@/panel-api/mailbox/mailbox";

export const dynamic = "force-dynamic";

export async function GET(request: Request): Promise<Response> {
    const denied = await guard(request, false);
    if (denied) {
        return denied;
    }
    try {
        return resultResponse(await getGoogleGrant());
    } catch {
        return errorResponse(502, "BAD_GATEWAY");
    }
}

export async function DELETE(request: Request): Promise<Response> {
    const denied = await guard(request, true);
    if (denied) {
        return denied;
    }
    try {
        return resultResponse(await revokeGoogleGrant(), 204);
    } catch {
        return errorResponse(502, "BAD_GATEWAY");
    }
}
