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
import { dateSchema, denyUnlessSignedIn, fail, idSchema, invalid, optionalText, parseId, text } from "@/app/actions/common";
import { publishAnnouncement, withdrawAnnouncement } from "@/panel-api/start/start";
import { ActionResult } from "@/panel-api/members/types";

// The API decides who may publish; the actions only shape and bound the requests.

const publishSchema = z.object({
    bodyId: idSchema,
    title: z.string().trim().min(1).max(120),
    content: z.string().trim().max(2000).optional(),
    linkUrl: z.string().trim().max(500).regex(/^https?:\/\/\S+$/i).optional(),
    urgentUntil: dateSchema.optional(),
});

export async function publishAnnouncementAction(formData: FormData): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const parsed = publishSchema.safeParse({
        bodyId: parseId(formData.get('bodyId')),
        title: text(formData, 'title'),
        content: optionalText(formData, 'content'),
        linkUrl: optionalText(formData, 'linkUrl'),
        urgentUntil: optionalText(formData, 'urgentUntil'),
    });
    if (!parsed.success) {
        return invalid(...parsed.error.issues.map(i => String(i.path[0])));
    }
    const result = await publishAnnouncement(parsed.data);
    if (!result.ok) {
        return fail(result.error);
    }
    revalidatePath('/');
    return {ok: true};
}

export async function withdrawAnnouncementAction(id: number): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!idSchema.safeParse(id).success) {
        return invalid('id');
    }
    const result = await withdrawAnnouncement(id);
    if (!result.ok) {
        return fail(result.error);
    }
    revalidatePath('/');
    return {ok: true};
}
