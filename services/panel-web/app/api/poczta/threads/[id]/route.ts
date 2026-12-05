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

import { getPanelServerSession } from "@/auth/authOptions";
import { errorResponse, guard, NO_STORE, resultResponse, validId } from "@/panel-api/mailbox/bff";
import { inlineImages } from "@/panel-api/mailbox/inlineImages";
import { getThread } from "@/panel-api/mailbox/mailbox";

export const dynamic = "force-dynamic";

export async function GET(request: Request, context: { params: Promise<{ id: string }> }): Promise<Response> {
    const denied = await guard(request, false);
    if (denied) {
        return denied;
    }
    const {id} = await context.params;
    if (!validId(id)) {
        return errorResponse(404, "NOT_FOUND");
    }
    const showImages = new URL(request.url).searchParams.get("images") === "show";

    try {
        const result = await getThread(id, showImages);
        if (!result.ok) {
            return resultResponse(result);
        }
        const user = (await getPanelServerSession())?.user;
        const thread = result.data;
        if (user) {
            thread.messages = await Promise.all(thread.messages.map(async message => ({
                ...message,
                html: message.html ? await inlineImages(message.html, user, request.signal) : message.html,
            })));
        }
        return Response.json(thread, {headers: NO_STORE});
    } catch {
        return errorResponse(502, "BAD_GATEWAY");
    }
}
