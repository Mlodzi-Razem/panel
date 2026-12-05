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

import { errorResponse, guard, queryOf, resultResponse } from "@/panel-api/mailbox/bff";
import { listThreads } from "@/panel-api/mailbox/mailbox";

export const dynamic = "force-dynamic";

export async function GET(request: Request): Promise<Response> {
    const denied = await guard(request, false);
    if (denied) {
        return denied;
    }
    const query = queryOf(request, ["label", "q", "pageToken", "size"]);
    if (query.q && query.q.length > 500) {
        return errorResponse(422, "INVALID_VALUE");
    }
    if (query.size && !/^\d{1,3}$/.test(query.size)) {
        return errorResponse(422, "INVALID_VALUE");
    }
    try {
        return resultResponse(await listThreads(query));
    } catch {
        return errorResponse(502, "BAD_GATEWAY");
    }
}
