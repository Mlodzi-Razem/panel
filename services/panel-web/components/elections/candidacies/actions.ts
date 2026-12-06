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

"use server";

import { denyUnlessSignedIn, fail } from "@/app/actions/common";
import { memberName } from "@/components/members/format";
import { listMembers } from "@/panel-api/members/members";
import type { ActionResult } from "@/panel-api/members/types";

export type CandidateHit = { id: number; name: string };

export async function searchCandidatesAction(query: string): Promise<ActionResult<CandidateHit[]>> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const q = query.trim();
    if (q.length < 2) {
        return {ok: true, data: []};
    }
    const result = await listMembers({q, size: 8});
    if (!result.ok) {
        return fail(result.error);
    }
    return {
        ok: true,
        data: result.data.items.map(item => ({id: item.id, name: memberName(item.fields) || `#${item.id}`})),
    };
}
