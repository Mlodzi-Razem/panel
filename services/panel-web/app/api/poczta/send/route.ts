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
import { MAX_ATTACHMENT_BYTES, MAX_ATTACHMENT_COUNT } from "@/panel-api/mailbox/limits";
import { sendMessage } from "@/panel-api/mailbox/mailbox";
import { composeBodySchema } from "@/panel-api/mailbox/types";

export const dynamic = "force-dynamic";

export async function POST(request: Request): Promise<Response> {
    const denied = await guard(request, true);
    if (denied) {
        return denied;
    }

    let incoming: FormData;
    try {
        incoming = await request.formData();
    } catch {
        return errorResponse(400, "BAD_REQUEST");
    }

    const rawMessage = incoming.get("message");
    if (typeof rawMessage !== "string") {
        return errorResponse(422, "INVALID_VALUE");
    }
    let message;
    try {
        message = composeBodySchema.safeParse(JSON.parse(rawMessage));
    } catch {
        return errorResponse(400, "BAD_REQUEST");
    }
    if (!message.success || message.data.to.length + message.data.cc.length + message.data.bcc.length === 0) {
        return errorResponse(422, "INVALID_VALUE");
    }

    const files = incoming.getAll("attachments").filter((value): value is File => value instanceof File && value.size > 0);
    const total = files.reduce((sum, file) => sum + file.size, 0);
    if (files.length > MAX_ATTACHMENT_COUNT || total > MAX_ATTACHMENT_BYTES) {
        return errorResponse(413, "ATTACHMENTS_TOO_LARGE");
    }

    const outgoing = new FormData();
    outgoing.set("message", new Blob([JSON.stringify(message.data)], {type: "application/json"}));
    for (const file of files) {
        outgoing.append("attachments", file, file.name);
    }

    try {
        return resultResponse(await sendMessage(outgoing));
    } catch {
        return errorResponse(502, "BAD_GATEWAY");
    }
}
