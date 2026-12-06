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

import {
    approveResultAction,
    putTrusteesAction,
    resolveTieAction,
} from "@/app/actions/elections";
import { FUNCTION_WARNING_CODES } from "@/panel-api/elections/types";
import type { ElectionResult, ElectionTrustee, FunctionWarningCode } from "@/panel-api/elections/types";
import type { ActionResult } from "@/panel-api/members/types";

function text(formData: FormData, name: string): string | undefined {
    const value = formData.get(name);
    if (typeof value !== "string") {
        return undefined;
    }
    const trimmed = value.trim();
    return trimmed.length > 0 ? trimmed : undefined;
}

export async function saveTrusteesFormAction(
    electionId: number,
    formData: FormData,
): Promise<ActionResult<ElectionTrustee[]>> {
    const memberIds = formData.getAll("memberIds").map(Number).filter(Number.isInteger);
    return putTrusteesAction(electionId, memberIds);
}

export async function resolveTieFormAction(
    electionId: number,
    candidacyIds: number[],
    formData: FormData,
): Promise<ActionResult<null>> {
    const ranked = candidacyIds
        .map(id => ({id, rank: Number(formData.get(`rank-${id}`))}))
        .sort((a, b) => a.rank - b.rank)
        .map(entry => entry.id);
    return resolveTieAction(electionId, {
        orderedCandidacyIds: ranked,
        decisionReference: text(formData, "decisionReference"),
        reason: text(formData, "reason"),
    });
}

export async function approveResultFormAction(
    electionId: number,
    formData: FormData,
): Promise<ActionResult<ElectionResult>> {
    const confirmedWarnings = formData.getAll("confirmedWarnings")
        .filter((value): value is FunctionWarningCode => FUNCTION_WARNING_CODES.some(code => code === value));
    return approveResultAction(electionId, {
        decisionReference: text(formData, "decisionReference"),
        termStart: text(formData, "termStart"),
        confirmedWarnings,
    });
}
