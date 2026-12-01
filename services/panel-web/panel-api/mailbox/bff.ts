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
import type { User } from "next-auth";
import { getPanelServerSession } from "@/auth/authOptions";
import FetchPanelApiClient from "@/panel-api/FetchPanelApiClient";
import { mailboxEnabled } from "@/config/env";
import { ApiError, ApiResult } from "@/panel-api/members/types";

const client = new FetchPanelApiClient();

export const NO_STORE = {"Cache-Control": "private, no-store"} as const;

const ID_PATTERN = /^[A-Za-z0-9_\-.]{1,160}$/;

export function validId(value: string): boolean {
    return ID_PATTERN.test(value);
}

export function errorResponse(status: number, code: string, message = code): Response {
    return Response.json({error: {status, code, message}}, {status, headers: NO_STORE});
}

export function apiErrorResponse(error: ApiError): Response {
    const status = error.status >= 400 && error.status < 600 ? error.status : 502;
    return Response.json({error: {status, code: error.code, message: error.message}}, {status, headers: NO_STORE});
}

export function resultResponse<T>(result: ApiResult<T>, successStatus = 200): Response {
    if (!result.ok) {
        return apiErrorResponse(result.error);
    }
    if (successStatus === 204) {
        return new Response(null, {status: 204, headers: NO_STORE});
    }
    return Response.json(result.data ?? null, {status: successStatus, headers: NO_STORE});
}

function isSameOrigin(request: Request): boolean {
    const origin = request.headers.get("origin");
    const host = (request.headers.get("x-forwarded-host") ?? request.headers.get("host"))?.split(",")[0].trim();
    if (!origin || !host) {
        return false;
    }
    try {
        return new URL(origin).host === host;
    } catch {
        return false;
    }
}

export async function guard(request: Request, mutating: boolean): Promise<Response | null> {
    if (!mailboxEnabled()) {
        return errorResponse(404, "NOT_FOUND");
    }
    if (mutating && !isSameOrigin(request)) {
        return errorResponse(403, "FORBIDDEN");
    }
    const session = await getPanelServerSession();
    if (!session?.user?.id) {
        return errorResponse(401, "UNAUTHENTICATED");
    }
    return null;
}

export async function readJson<T>(request: Request, schema: z.ZodType<T>): Promise<T | Response> {
    let raw: unknown;
    try {
        raw = await request.json();
    } catch {
        return errorResponse(400, "BAD_REQUEST");
    }
    const parsed = schema.safeParse(raw);
    return parsed.success ? parsed.data : errorResponse(422, "INVALID_VALUE");
}

export function queryOf(request: Request, names: string[]): Record<string, string> {
    const url = new URL(request.url);
    const out: Record<string, string> = {};
    for (const name of names) {
        const value = url.searchParams.get(name);
        if (value) {
            out[name] = value;
        }
    }
    return out;
}

const STREAM_HEADERS = ["content-type", "content-disposition", "content-length"] as const;

export type StreamKind = "attachment" | "image";

export async function streamFromApi(
    request: Request, path: string, query: Record<string, string>, kind: StreamKind,
): Promise<Response> {
    const session = await getPanelServerSession();
    if (!session?.user?.id) {
        return errorResponse(401, "UNAUTHENTICATED");
    }

    const qs = new URLSearchParams(query).toString();
    let upstream: Response;
    try {
        upstream = await client.callApi(
            {url: qs ? `${path}?${qs}` : path, method: "GET", headers: {Accept: "*/*"}},
            {user: session.user, cache: "no-store", signal: request.signal});
    } catch {
        return errorResponse(503, "UNAVAILABLE");
    }

    if (!upstream.ok || !upstream.body) {
        await upstream.body?.cancel();
        return errorResponse(upstream.status >= 400 ? upstream.status : 502, `HTTP_${upstream.status}`);
    }

    const contentType = upstream.headers.get("content-type") ?? "application/octet-stream";
    if (kind === "image" && !/^image\//i.test(contentType)) {
        await upstream.body.cancel();
        return errorResponse(415, "UNSUPPORTED_MEDIA_TYPE");
    }

    const headers = new Headers(NO_STORE);
    for (const name of STREAM_HEADERS) {
        const value = upstream.headers.get(name);
        if (value) {
            headers.set(name, value);
        }
    }
    headers.set("X-Content-Type-Options", "nosniff");
    headers.set("Content-Security-Policy", "sandbox; default-src 'none'");
    if (kind === "attachment" && !/^attachment/i.test(headers.get("content-disposition") ?? "")) {
        headers.set("Content-Disposition", "attachment");
    }
    if (kind === "image" && !headers.has("content-disposition")) {
        headers.set("Content-Disposition", "inline");
    }

    return new Response(upstream.body, {status: 200, headers});
}

export async function streamEvents(request: Request, path: string): Promise<Response> {
    const session = await getPanelServerSession();
    if (!session?.user?.id) {
        return errorResponse(401, "UNAUTHENTICATED");
    }
    let upstream: Response;
    try {
        upstream = await client.callApi(
            {url: path, method: "GET", headers: {Accept: "text/event-stream"}},
            {user: session.user, cache: "no-store", signal: request.signal});
    } catch {
        return errorResponse(503, "UNAVAILABLE");
    }
    if (!upstream.ok || !upstream.body) {
        await upstream.body?.cancel();
        return errorResponse(upstream.status >= 400 ? upstream.status : 502, `HTTP_${upstream.status}`);
    }
    return new Response(upstream.body, {
        status: 200,
        headers: {
            "Content-Type": "text/event-stream; charset=utf-8",
            "Cache-Control": "no-cache, no-transform",
            "X-Accel-Buffering": "no",
            "X-Content-Type-Options": "nosniff",
        },
    });
}

export async function fetchForInline(user: User, path: string, signal?: AbortSignal): Promise<Response> {
    return client.callApi({url: path, method: "GET", headers: {Accept: "image/*"}}, {user, cache: "no-store", signal});
}
