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
    archiveNationalChannel,
    connectNationalChannel,
    updateBinding,
    clearBestAnswer,
    COMPOSABLE_KINDS,
    connectBinding,
    createCommunityThread,
    importBindingHistory,
    markBestAnswer,
    reconnectBinding,
    reactToMessage,
    replyInThread,
    switchBindingToNative,
} from "@/panel-api/community/community";
import { ActionResult, ApiResult } from "@/panel-api/members/types";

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

export async function reactAction(messageId: string, emoji: string): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!/^spaces\/[A-Za-z0-9_-]{1,100}\/messages\/[A-Za-z0-9_.-]{1,200}$/.test(messageId)) {
        return invalid('messageId');
    }
    const result = await reactToMessage(messageId, emoji);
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

function normalizeOwnerRef(kind: string, value: string): string {
    const trimmed = value.trim();
    return kind === 'BODY' || kind === 'DISTRICT' ? trimmed : trimmed.toUpperCase().replace(/[^A-Z0-9]+/g, '_').replace(/^_+|_+$/g, '');
}

function normalizeSpaceName(value: string | undefined): string | undefined {
    if (!value) {
        return undefined;
    }
    const trimmed = value.trim();
    const match = trimmed.match(/(?:spaces\/|\/room\/|\/space\/|#chat\/space\/)([A-Za-z0-9_-]{1,100})/);
    if (match) {
        return `spaces/${match[1]}`;
    }
    return /^[A-Za-z0-9_-]{1,100}$/.test(trimmed) ? `spaces/${trimmed}` : trimmed;
}

function refreshBindings() {
    revalidatePath('/kawiarnia', 'layout');
}

export async function connectBindingAction(formData: FormData): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const ownerKind = text(formData, 'ownerKind') || 'COMMUNITY';
    const provider = text(formData, 'provider') || 'GOOGLE_CHAT';
    const ownerRef = normalizeOwnerRef(ownerKind, text(formData, 'ownerRef') || 'KAWIARNIA');
    const spaceName = normalizeSpaceName(optionalText(formData, 'spaceName'));
    const parsed = bindingSchema.safeParse({
        ownerKind,
        ownerRef,
        purpose: text(formData, 'purpose') || 'GENERAL',
        provider,
        spaceName,
        membershipGroup: optionalText(formData, 'membershipGroup'),
        driveFolderUrl: optionalText(formData, 'driveFolderUrl'),
    });
    if (!parsed.success) {
        return invalid(...parsed.error.issues.map(i => String(i.path[0])));
    }
    const ownerPattern = ownerKind === 'BODY' || ownerKind === 'DISTRICT' ? /^[0-9]{1,18}$/ : /^[A-Z0-9_]{1,40}$/;
    const wrong = [
        ...(ownerPattern.test(ownerRef) ? [] : ['ownerRef']),
        ...(provider === 'GOOGLE_CHAT' && !(spaceName && spaceSchema.safeParse(spaceName).success) ? ['spaceName'] : []),
    ];
    if (wrong.length > 0) {
        return invalid(...wrong);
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
    const space = spaceSchema.safeParse(normalizeSpaceName(text(formData, 'spaceName')) ?? '');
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

export async function updateBindingAction(id: number, formData: FormData): Promise<ActionResult> {
    return bindingOperation(id, bindingId => updateBinding(bindingId, {
        membershipGroup: optionalText(formData, 'membershipGroup'),
        driveFolderUrl: optionalText(formData, 'driveFolderUrl'),
    }));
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

export async function connectNationalChannelAction(formData: FormData): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const spaceName = normalizeSpaceName(optionalText(formData, 'spaceName'));
    if (!spaceName || !/^spaces\/[A-Za-z0-9_-]{1,100}$/.test(spaceName)) {
        return invalid('spaceName');
    }
    const result = await connectNationalChannel(spaceName);
    if (!result.ok) {
        return fail(result.error);
    }
    refreshBindings();
    return {ok: true};
}

export async function archiveNationalChannelAction(id: number): Promise<ActionResult> {
    return bindingOperation(id, archiveNationalChannel);
}
