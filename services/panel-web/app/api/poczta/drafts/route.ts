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

import { errorResponse, guard, readJson, resultResponse } from "@/panel-api/mailbox/bff";
import { createDraft } from "@/panel-api/mailbox/mailbox";
import { composeBodySchema } from "@/panel-api/mailbox/types";

export const dynamic = "force-dynamic";

export async function POST(request: Request): Promise<Response> {
    const denied = await guard(request, true);
    if (denied) {
        return denied;
    }
    const body = await readJson(request, composeBodySchema);
    if (body instanceof Response) {
        return body;
    }
    try {
        return resultResponse(await createDraft(body));
    } catch {
        return errorResponse(502, "BAD_GATEWAY");
    }
}
