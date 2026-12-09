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
import { listMessages, postMessage, postMessageWithFiles } from "@/panel-api/chat/chat";
import { validRef, validThread } from "@/panel-api/chat/refs";
import { MAX_CHAT_BYTES, MAX_CHAT_FILES, postBodySchema, postWithFilesBodySchema } from "@/panel-api/chat/types";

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
    if ((request.headers.get("content-type") ?? "").startsWith("multipart/form-data")) {
        return postWithFiles(request, space);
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

async function postWithFiles(request: Request, space: string): Promise<Response> {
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
        message = postWithFilesBodySchema.safeParse(JSON.parse(rawMessage));
    } catch {
        return errorResponse(400, "BAD_REQUEST");
    }
    if (!message.success) {
        return errorResponse(422, "INVALID_VALUE");
    }
    const files = incoming.getAll("files").filter((value): value is File => value instanceof File && value.size > 0);
    if (files.length === 0 && !message.data.text.trim()) {
        return errorResponse(422, "INVALID_VALUE");
    }
    const total = files.reduce((sum, file) => sum + file.size, 0);
    if (files.length > MAX_CHAT_FILES || total > MAX_CHAT_BYTES) {
        return errorResponse(413, "CHAT_ATTACHMENT_TOO_LARGE");
    }
    const outgoing = new FormData();
    outgoing.set("message", new Blob([JSON.stringify(message.data)], {type: "application/json"}));
    for (const file of files) {
        outgoing.append("files", file, file.name);
    }
    try {
        return resultResponse(await postMessageWithFiles(space, outgoing));
    } catch {
        return errorResponse(502, "BAD_GATEWAY");
    }
}
