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

/*
 * Types and constants of the organ administration (/ustawienia/organy). No imports from the API client here:
 * client components import this file, and the client pulls in next/headers.
 */

export const SCOPES = ['BODY', 'LOCAL', 'GLOBAL'] as const;
export type Scope = typeof SCOPES[number];
export const scopeSchema = z.enum(SCOPES);

export const CARDINALITIES = ['MANY', 'ONE_PER_DISTRICT', 'ONE_NATIONAL'] as const;
export type Cardinality = typeof CARDINALITIES[number];
export const cardinalitySchema = z.enum(CARDINALITIES);

const textSchema = z.object({pl: z.string(), en: z.string()});

export const catalogSchema = z.object({
    groups: z.array(z.object({code: z.string(), name: textSchema})),
    permissions: z.array(z.object({
        code: z.string(),
        short: z.string(),
        group: z.string(),
        name: textSchema,
        description: textSchema,
        scopes: z.array(scopeSchema),
        sensitive: z.boolean(),
    })),
});

export const kindSummarySchema = z.object({
    id: z.number(),
    name: z.string(),
    kind: z.string(),
    scope: z.enum(['LOCAL', 'GLOBAL']),
    cardinality: cardinalitySchema,
    statutory: z.boolean(),
    archived: z.boolean(),
    organCount: z.number(),
    functionCount: z.number(),
});

export const functionViewSchema = z.object({
    id: z.number(),
    name: z.string(),
    code: z.string().nullish(),
    isDefault: z.boolean(),
    archived: z.boolean(),
    currentHolders: z.number(),
});

export const kindDetailSchema = z.object({
    summary: kindSummarySchema,
    parentTemplateId: z.number().nullish(),
    functions: z.array(functionViewSchema),
    archiveBlocker: z.string().nullish(),
});

export const matrixSchema = z.object({
    kindId: z.number(),
    functions: z.array(functionViewSchema),
    cells: z.array(z.object({functionId: z.number(), permission: z.string(), scope: scopeSchema})),
});

export const matrixPreviewSchema = z.object({
    applied: z.boolean(),
    changes: z.array(z.object({
        functionId: z.number(),
        permission: z.string(),
        from: scopeSchema.nullish(),
        to: scopeSchema.nullish(),
    })),
    affectedMembers: z.number(),
});

export type Catalog = z.infer<typeof catalogSchema>;
export type CatalogPermission = Catalog['permissions'][number];
export type KindSummary = z.infer<typeof kindSummarySchema>;
export type FunctionView = z.infer<typeof functionViewSchema>;
export type KindDetail = z.infer<typeof kindDetailSchema>;
export type Matrix = z.infer<typeof matrixSchema>;
export type MatrixPreview = z.infer<typeof matrixPreviewSchema>;

/** One edited cell: a null scope means the function does not hold the permission. */
export type CellChange = { functionId: number; permission: string; scope: Scope | null };

export const cellKey = (functionId: number, permission: string) => `${functionId}:${permission}`;

/** A national organ has no district, so "okręg organu" makes no sense for it. */
export function scopesFor(allowed: readonly Scope[], kindScope: 'LOCAL' | 'GLOBAL'): Scope[] {
    return allowed.filter(s => !(s === 'LOCAL' && kindScope === 'GLOBAL'));
}
