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

import { linkedResourceKinds } from "@/panel-api/members/bodyCompositionKinds";

export { linkedResourceKinds };

export const linkedResourceSchema = z.object({
    id: z.number(),
    bodyId: z.number(),
    kind: z.string(),
    address: z.string(),
    label: z.string().nullish(),
});

export const chatSpaceSchema = z.object({
    id: z.number().optional(),
    displayName: z.string(),
    provider: z.string(),
    spaceName: z.string().nullish(),
    channel: z.boolean().optional(),
});

export const accessPreviewSchema = z.object({
    functionName: z.string(),
    mainGroup: z.string().nullish(),
    linkedResources: z.array(linkedResourceSchema),
    chatSpaces: z.array(chatSpaceSchema),
    permissions: z.array(z.object({permission: z.string(), scope: z.string()})),
    syncMode: z.string(),
});

export const bodyResourcesSchema = z.object({
    mainGroup: z.string().nullish(),
    linkedResources: z.array(linkedResourceSchema),
    chatSpaces: z.array(chatSpaceSchema),
});

export const syncStatusSchema = z.object({
    state: z.string(),
    errorCode: z.string().nullish(),
    attempts: z.number(),
    pendingSince: z.string().nullish(),
    lastAttemptAt: z.string().nullish(),
    lastSuccessAt: z.string().nullish(),
    nextAttemptAt: z.string().nullish(),
    plannedChanges: z.number().nullish(),
    appliedChanges: z.number().nullish(),
});

export const syncResponseSchema = z.object({
    mode: z.string(),
    status: syncStatusSchema,
});

export const syncReportSchema = z.object({
    mode: z.string(),
    compared: z.boolean(),
    groups: z.array(z.object({
        group: z.string(),
        missing: z.boolean(),
        desiredCount: z.number(),
        toAdd: z.array(z.string()),
        toRemove: z.array(z.string()),
    })),
});

export type LinkedResource = z.infer<typeof linkedResourceSchema>;
export type AccessPreview = z.infer<typeof accessPreviewSchema>;
export type BodyResources = z.infer<typeof bodyResourcesSchema>;
export type SyncStatus = z.infer<typeof syncStatusSchema>;
export type SyncResponse = z.infer<typeof syncResponseSchema>;
export type SyncReport = z.infer<typeof syncReportSchema>;
