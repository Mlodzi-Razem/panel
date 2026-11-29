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
import { denyUnlessSignedIn, fail, invalid, optionalText, text } from "@/app/actions/common";
import {
    archiveBinding,
    clearBestAnswer,
    COMPOSABLE_KINDS,
    connectBinding,
    createCommunityThread,
    importBindingHistory,
    markBestAnswer,
    reconnectBinding,
    replyInThread,
    switchBindingToNative,
} from "@/panel-api/community/community";
import { ActionResult, ApiResult } from "@/panel-api/members/types";

// Rules (who marks, which kinds, how many options) are the API's; these actions only shape the requests.

const idText = z.string().trim().min(1).max(300);

const createSchema = z.object({
    kind: z.enum(COMPOSABLE_KINDS),
    topic: z.string().trim().max(60).optional(),
    text: z.string().trim().min(1).max(3000),
    options: z.array(z.string().trim().min(1).max(100)).max(6),
});

export async function createThreadAction(formData: FormData): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const options = formData.getAll('options')
        .map(o => (typeof o === 'string' ? o.trim() : ''))
        .filter(o => o.length > 0);
    const parsed = createSchema.safeParse({
        kind: text(formData, 'kind'),
        topic: optionalText(formData, 'topic'),
        text: text(formData, 'text'),
        options: text(formData, 'kind') === 'POLL' ? options : [],
    });
    if (!parsed.success) {
        return invalid(...parsed.error.issues.map(i => String(i.path[0])));
    }
    const result = await createCommunityThread(parsed.data);
    if (!result.ok) {
        return fail(result.error);
    }
    revalidatePath('/kawiarnia');
    revalidatePath('/');
    return {ok: true};
}

export async function markBestAnswerAction(threadId: string, replyId: string): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!idText.safeParse(threadId).success || !idText.safeParse(replyId).success) {
        return invalid('threadId');
    }
    const result = await markBestAnswer(threadId, replyId);
    if (!result.ok) {
        return fail(result.error);
    }
    revalidatePath('/kawiarnia');
    return {ok: true};
}

export async function clearBestAnswerAction(threadId: string): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!idText.safeParse(threadId).success) {
        return invalid('threadId');
    }
    const result = await clearBestAnswer(threadId);
    if (!result.ok) {
        return fail(result.error);
    }
    revalidatePath('/kawiarnia');
    return {ok: true};
}

export async function replyAction(threadId: string, formData: FormData): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const body = z.object({threadId: idText, text: z.string().trim().min(1).max(3000)})
        .safeParse({threadId, text: text(formData, 'text')});
    if (!body.success) {
        return invalid('text');
    }
    const result = await replyInThread(body.data.threadId, body.data.text);
    if (!result.ok) {
        return fail(result.error);
    }
    revalidatePath('/kawiarnia');
    return {ok: true};
}

// Binding administration: the API allows admins only; these actions shape and bound the input.

const bindingSchema = z.object({
    ownerKind: z.enum(['COMMUNITY', 'BODY', 'DISTRICT', 'GROUP']),
    ownerRef: z.string().trim().min(1).max(40),
    purpose: z.enum(['GENERAL', 'ANNOUNCEMENTS']),
    provider: z.enum(['GOOGLE_CHAT', 'PANEL_NATIVE']),
    spaceName: z.string().trim().max(120).optional(),
    membershipGroup: z.string().trim().max(200).optional(),
    driveFolderUrl: z.string().trim().max(500).optional(),
});

const spaceSchema = z.string().trim().regex(/^spaces\/[A-Za-z0-9_-]{1,100}$/);

function refreshBindings() {
    revalidatePath('/kawiarnia', 'layout');
}

export async function connectBindingAction(formData: FormData): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const parsed = bindingSchema.safeParse({
        ownerKind: text(formData, 'ownerKind'),
        ownerRef: text(formData, 'ownerRef'),
        purpose: text(formData, 'purpose') || 'GENERAL',
        provider: text(formData, 'provider'),
        spaceName: optionalText(formData, 'spaceName'),
        membershipGroup: optionalText(formData, 'membershipGroup'),
        driveFolderUrl: optionalText(formData, 'driveFolderUrl'),
    });
    if (!parsed.success) {
        return invalid(...parsed.error.issues.map(i => String(i.path[0])));
    }
    const result = await connectBinding(parsed.data);
    if (!result.ok) {
        return fail(result.error);
    }
    refreshBindings();
    return {ok: true};
}

export async function reconnectBindingAction(id: number, formData: FormData): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const space = spaceSchema.safeParse(text(formData, 'spaceName'));
    if (!Number.isInteger(id) || id <= 0 || !space.success) {
        return invalid('spaceName');
    }
    const result = await reconnectBinding(id, space.data);
    if (!result.ok) {
        return fail(result.error);
    }
    refreshBindings();
    return {ok: true};
}

async function bindingOperation(id: number, run: (id: number) => Promise<ApiResult<unknown>>): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!Number.isInteger(id) || id <= 0) {
        return invalid('id');
    }
    const result = await run(id);
    if (!result.ok) {
        return fail(result.error);
    }
    refreshBindings();
    return {ok: true};
}

export async function archiveBindingAction(id: number): Promise<ActionResult> {
    return bindingOperation(id, archiveBinding);
}
export async function switchBindingToNativeAction(id: number): Promise<ActionResult> {
    return bindingOperation(id, switchBindingToNative);
}
export async function importHistoryAction(id: number): Promise<ActionResult> {
    return bindingOperation(id, importBindingHistory);
}
