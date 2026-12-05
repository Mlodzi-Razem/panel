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

import { errorResponse, guard, streamFromApi, validId } from "@/panel-api/mailbox/bff";

export const dynamic = "force-dynamic";

export async function GET(
    request: Request, context: { params: Promise<{ mid: string; aid: string }> },
): Promise<Response> {
    const denied = await guard(request, false);
    if (denied) {
        return denied;
    }
    const {mid, aid} = await context.params;
    if (!validId(mid) || !/^[A-Za-z0-9_\-.%]{1,1024}$/.test(aid)) {
        return errorResponse(404, "NOT_FOUND");
    }
    return streamFromApi(
        request, `/mailbox/messages/${encodeURIComponent(mid)}/attachments/${encodeURIComponent(aid)}`, {}, "attachment");
}
