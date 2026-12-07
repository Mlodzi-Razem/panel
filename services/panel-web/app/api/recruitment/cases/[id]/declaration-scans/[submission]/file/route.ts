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

import { fetchDeclarationScanFile } from "@/panel-api/members/recruitment";

export const dynamic = "force-dynamic";

const ALLOWED_TYPES = new Set(["application/pdf", "image/jpeg", "image/png"]);

function empty(status: number): Response {
    return new Response(null, {status, headers: {"Cache-Control": "no-store"}});
}

export async function GET(
    _request: Request,
    context: { params: Promise<{ id: string; submission: string }> },
): Promise<Response> {
    const {id, submission} = await context.params;
    const caseId = Number.parseInt(id, 10);
    const submissionId = Number.parseInt(submission, 10);
    if (!Number.isSafeInteger(caseId) || caseId <= 0 || !Number.isSafeInteger(submissionId) || submissionId <= 0) {
        return empty(404);
    }

    const upstream = await fetchDeclarationScanFile(caseId, submissionId);
    const contentType = upstream.headers.get("content-type")?.split(";")[0].trim() ?? "";
    if (!upstream.ok || !upstream.body || !ALLOWED_TYPES.has(contentType)) {
        return empty(upstream.status >= 400 && upstream.status < 600 ? upstream.status : 502);
    }

    return new Response(upstream.body, {
        status: 200,
        headers: {
            "Content-Type": contentType,
            "Content-Disposition": "inline",
            "X-Content-Type-Options": "nosniff",
            "Cache-Control": "private, no-store",
        },
    });
}
