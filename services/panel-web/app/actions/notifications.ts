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
import { denyUnlessSignedIn, fail, idSchema, invalid } from "@/app/actions/common";
import {
    CHANNELS,
    getUnreadCount,
    markAllNotificationsRead,
    markNotificationRead,
    MODES,
    saveNotificationPreferences,
} from "@/panel-api/notifications/notifications";
import { ActionResult } from "@/panel-api/members/types";

/** Polled by the bell every minute; any failure simply keeps the last number on screen. */
export async function unreadCountAction(): Promise<number | null> {
    if (await denyUnlessSignedIn()) {
        return null;
    }
    const result = await getUnreadCount();
    return result.ok ? result.data.unread : null;
}

export async function markReadAction(id: number): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!idSchema.safeParse(id).success) {
        return invalid('id');
    }
    const result = await markNotificationRead(id);
    if (!result.ok) {
        return fail(result.error);
    }
    revalidatePath('/powiadomienia');
    return {ok: true};
}

export async function markAllReadAction(): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const result = await markAllNotificationsRead();
    if (!result.ok) {
        return fail(result.error);
    }
    revalidatePath('/powiadomienia');
    return {ok: true};
}

const changesSchema = z.array(z.object({
    category: z.string().regex(/^[A-Z_]{3,64}$/),
    channel: z.enum(CHANNELS),
    mode: z.enum(MODES),
})).max(100);

export async function savePreferencesAction(formData: FormData): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    // inputs are named "<CATEGORY>:<CHANNEL>" and hold the mode
    const changes = [...formData.entries()]
        .filter(([name]) => /^[A-Z_]+:[A-Z]+$/.test(name))
        .map(([name, value]) => {
            const [category, channel] = name.split(':');
            return {category, channel, mode: String(value)};
        });
    const parsed = changesSchema.safeParse(changes);
    if (!parsed.success) {
        return invalid('preferences');
    }
    const result = await saveNotificationPreferences(parsed.data);
    if (!result.ok) {
        return fail(result.error);
    }
    revalidatePath('/powiadomienia', 'layout');
    return {ok: true};
}
