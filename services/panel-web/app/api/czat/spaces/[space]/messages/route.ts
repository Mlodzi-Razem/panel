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

import { errorResponse, guard, queryOf, readJson, resultResponse } from "@/panel-api/mailbox/bff";
import { listMessages, postMessage } from "@/panel-api/chat/chat";
import { validRef, validThread } from "@/panel-api/chat/refs";
import { postBodySchema } from "@/panel-api/chat/types";

export const dynamic = "force-dynamic";

export async function GET(request: Request, context: { params: Promise<{ space: string }> }): Promise<Response> {
    const denied = await guard(request, false);
    if (denied) {
        return denied;
    }
    const {space} = await context.params;
    if (!validRef(space)) {
        return errorResponse(404, "NOT_FOUND");
    }
    const query = queryOf(request, ["pageToken", "thread"]);
    if (query.pageToken && query.pageToken.length > 1024) {
        return errorResponse(422, "INVALID_VALUE");
    }
    if (query.thread && !validThread(query.thread)) {
        return errorResponse(422, "INVALID_VALUE");
    }
    try {
        return resultResponse(await listMessages(space, query));
    } catch {
        return errorResponse(502, "BAD_GATEWAY");
    }
}

export async function POST(request: Request, context: { params: Promise<{ space: string }> }): Promise<Response> {
    const denied = await guard(request, true);
    if (denied) {
        return denied;
    }
    const {space} = await context.params;
    if (!validRef(space)) {
        return errorResponse(404, "NOT_FOUND");
    }
    const body = await readJson(request, postBodySchema);
    if (body instanceof Response) {
        return body;
    }
    try {
        return resultResponse(await postMessage(space, body));
    } catch {
        return errorResponse(502, "BAD_GATEWAY");
    }
}
