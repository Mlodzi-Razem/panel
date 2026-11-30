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
import {
    denyUnlessSignedIn,
    fail,
    idSchema,
    invalid,
    optionalText,
    text,
} from "@/app/actions/common";
import {
    addLinkedResource,
    getAccessPreview,
    getSyncReport,
    removeLinkedResource,
    runSync,
} from "@/panel-api/members/bodyComposition";
import {
    AccessPreview,
    linkedResourceKinds,
    SyncReport,
    SyncResponse,
} from "@/panel-api/members/bodyCompositionTypes";
import { ActionResult } from "@/panel-api/members/types";

function refresh(bodyId: number) {
    revalidatePath(`/bodies/${bodyId}`);
}

export async function accessPreviewAction(bodyId: number, memberTypeId: number): Promise<ActionResult<AccessPreview>> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!idSchema.safeParse(bodyId).success || !idSchema.safeParse(memberTypeId).success) {
        return invalid('memberTypeId');
    }
    const result = await getAccessPreview(bodyId, memberTypeId);
    return result.ok ? {ok: true, data: result.data} : fail(result.error);
}

export async function addLinkedResourceAction(bodyId: number, formData: FormData): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const kind = text(formData, 'kind');
    const address = text(formData, 'address');
    if (!idSchema.safeParse(bodyId).success || !(linkedResourceKinds as readonly string[]).includes(kind)
        || address.length === 0 || address.length > 300) {
        return invalid('kind', 'address');
    }
    const label = optionalText(formData, 'label');
    if (label !== undefined && label.length > 120) {
        return invalid('label');
    }
    const result = await addLinkedResource(bodyId, {kind, address, ...(label ? {label} : {})});
    if (!result.ok) {
        return fail(result.error);
    }
    refresh(bodyId);
    return {ok: true};
}

export async function removeLinkedResourceAction(bodyId: number, resourceId: number): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!idSchema.safeParse(bodyId).success || !idSchema.safeParse(resourceId).success) {
        return invalid('id');
    }
    const result = await removeLinkedResource(bodyId, resourceId);
    if (!result.ok) {
        return fail(result.error);
    }
    refresh(bodyId);
    return {ok: true};
}

export async function syncReportAction(bodyId: number): Promise<ActionResult<SyncReport>> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!idSchema.safeParse(bodyId).success) {
        return invalid('id');
    }
    const result = await getSyncReport(bodyId);
    return result.ok ? {ok: true, data: result.data} : fail(result.error);
}

export async function runSyncAction(bodyId: number): Promise<ActionResult<SyncResponse>> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!idSchema.safeParse(bodyId).success) {
        return invalid('id');
    }
    const result = await runSync(bodyId);
    if (!result.ok) {
        return fail(result.error);
    }
    refresh(bodyId);
    return {ok: true, data: result.data};
}
