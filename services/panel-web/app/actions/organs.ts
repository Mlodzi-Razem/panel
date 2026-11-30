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

import { revalidatePath } from "next/cache";
import * as z from "zod";
import { denyUnlessSignedIn, fail, idSchema, invalid, optionalText, parseId, text } from "@/app/actions/common";
import {
    addFunction,
    archiveFunction,
    archiveKind,
    createKind,
    putMatrix,
    renameFunction,
    restoreFunction,
    restoreKind,
    updateKind,
} from "@/panel-api/organs/organs";
import { cardinalitySchema, MatrixPreview, scopeSchema } from "@/panel-api/organs/types";
import { ActionResult } from "@/panel-api/members/types";

const cellsSchema = z.array(z.object({
    functionId: idSchema,
    permission: z.string().regex(/^[A-Z_]{3,64}$/),
    scope: scopeSchema.nullable(),
})).max(1000);

function refresh() {
    revalidatePath('/ustawienia/organy', 'layout');
    revalidatePath('/bodies', 'layout');
}

export async function createKindAction(formData: FormData): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const scope = z.enum(['LOCAL', 'GLOBAL']).safeParse(formData.get('scope'));
    const cardinality = cardinalitySchema.safeParse(formData.get('cardinality'));
    if (!scope.success || !cardinality.success) {
        return invalid('scope', 'cardinality');
    }
    const functions = text(formData, 'functions').split('\n').map(f => f.trim()).filter(f => f.length > 0);
    const copyFrom = parseId(formData.get('copyPermissionsFromKindId'));
    const result = await createKind({
        name: text(formData, 'name'),
        scope: scope.data,
        cardinality: cardinality.data,
        functions,
        ...(copyFrom !== null ? {copyPermissionsFromKindId: copyFrom} : {}),
    });
    if (!result.ok) {
        return fail(result.error);
    }
    refresh();
    return {ok: true, redirectTo: `/ustawienia/organy/${result.data.summary.id}`};
}

export async function updateKindAction(id: number, formData: FormData): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!idSchema.safeParse(id).success) {
        return invalid('id');
    }
    const cardinality = optionalText(formData, 'cardinality');
    const parsed = cardinality === undefined ? null : cardinalitySchema.safeParse(cardinality);
    if (parsed && !parsed.success) {
        return invalid('cardinality');
    }
    const result = await updateKind(id, {
        name: text(formData, 'name'),
        ...(parsed ? {cardinality: parsed.data} : {}),
    });
    if (!result.ok) {
        return fail(result.error);
    }
    refresh();
    return {ok: true};
}

export async function setKindArchivedAction(id: number, archived: boolean): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!idSchema.safeParse(id).success) {
        return invalid('id');
    }
    const result = await (archived ? archiveKind(id) : restoreKind(id));
    if (!result.ok) {
        return fail(result.error);
    }
    refresh();
    return {ok: true};
}

export async function addFunctionAction(kindId: number, formData: FormData): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!idSchema.safeParse(kindId).success) {
        return invalid('id');
    }
    const result = await addFunction(kindId, text(formData, 'name'));
    if (!result.ok) {
        return fail(result.error);
    }
    refresh();
    return {ok: true};
}

export async function renameFunctionAction(id: number, formData: FormData): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!idSchema.safeParse(id).success) {
        return invalid('id');
    }
    const result = await renameFunction(id, text(formData, 'name'));
    if (!result.ok) {
        return fail(result.error);
    }
    refresh();
    return {ok: true};
}

export async function setFunctionArchivedAction(id: number, archived: boolean): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!idSchema.safeParse(id).success) {
        return invalid('id');
    }
    const result = await (archived ? archiveFunction(id) : restoreFunction(id));
    if (!result.ok) {
        return fail(result.error);
    }
    refresh();
    return {ok: true};
}

/** Preview (dryRun) or save of the edited cells; the server checks scopes against the catalogue again. */
export async function saveMatrixAction(
    kindId: number,
    cells: unknown,
    dryRun: boolean,
): Promise<ActionResult<MatrixPreview>> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const parsed = cellsSchema.safeParse(cells);
    if (!idSchema.safeParse(kindId).success || !parsed.success) {
        return invalid('cells');
    }
    const result = await putMatrix(kindId, parsed.data, dryRun);
    if (!result.ok) {
        return fail(result.error);
    }
    if (!dryRun) {
        refresh();
    }
    return {ok: true, data: result.data};
}
