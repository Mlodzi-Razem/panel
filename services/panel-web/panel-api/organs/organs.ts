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
import { apiCall } from "@/panel-api/members/client";
import {
    CellChange,
    Cardinality,
    catalogSchema,
    kindDetailSchema,
    kindSummarySchema,
    matrixPreviewSchema,
    matrixSchema,
} from "@/panel-api/organs/types";
import { ApiResult } from "@/panel-api/members/types";
import type { Catalog, KindDetail, KindSummary, Matrix, MatrixPreview } from "@/panel-api/organs/types";

export const getPermissionCatalog = (): Promise<ApiResult<Catalog>> =>
    apiCall({method: 'GET', path: '/permissions/catalog'}, catalogSchema);

export const listKinds = (): Promise<ApiResult<KindSummary[]>> =>
    apiCall({method: 'GET', path: '/organs/kinds'}, z.array(kindSummarySchema));

export const getKind = (id: number): Promise<ApiResult<KindDetail>> =>
    apiCall({method: 'GET', path: `/organs/kinds/${id}`}, kindDetailSchema);

export const getMatrix = (id: number): Promise<ApiResult<Matrix>> =>
    apiCall({method: 'GET', path: `/organs/kinds/${id}/matrix`}, matrixSchema);

export type NewKind = {
    name: string;
    scope: 'LOCAL' | 'GLOBAL';
    cardinality: Cardinality;
    functions: string[];
    copyPermissionsFromKindId?: number;
};

export const createKind = (body: NewKind): Promise<ApiResult<KindDetail>> =>
    apiCall({method: 'POST', path: '/organs/kinds', body}, kindDetailSchema);

export const updateKind = (id: number, body: { name?: string; cardinality?: Cardinality }): Promise<ApiResult<KindDetail>> =>
    apiCall({method: 'PATCH', path: `/organs/kinds/${id}`, body}, kindDetailSchema);

export const archiveKind = (id: number): Promise<ApiResult<KindDetail>> =>
    apiCall({method: 'POST', path: `/organs/kinds/${id}/archive`, body: {}}, kindDetailSchema);

export const restoreKind = (id: number): Promise<ApiResult<KindDetail>> =>
    apiCall({method: 'POST', path: `/organs/kinds/${id}/restore`, body: {}}, kindDetailSchema);

export const addFunction = (kindId: number, name: string): Promise<ApiResult<KindDetail>> =>
    apiCall({method: 'POST', path: `/organs/kinds/${kindId}/functions`, body: {name}}, kindDetailSchema);

export const renameFunction = (id: number, name: string): Promise<ApiResult<KindDetail>> =>
    apiCall({method: 'PATCH', path: `/organs/functions/${id}`, body: {name}}, kindDetailSchema);

export const archiveFunction = (id: number): Promise<ApiResult<KindDetail>> =>
    apiCall({method: 'POST', path: `/organs/functions/${id}/archive`, body: {}}, kindDetailSchema);

export const restoreFunction = (id: number): Promise<ApiResult<KindDetail>> =>
    apiCall({method: 'POST', path: `/organs/functions/${id}/restore`, body: {}}, kindDetailSchema);

/** With dryRun nothing is saved: the answer says what would change and for how many people. */
export const putMatrix = (id: number, cells: CellChange[], dryRun: boolean): Promise<ApiResult<MatrixPreview>> =>
    apiCall({method: 'PUT', path: `/organs/kinds/${id}/matrix?dryRun=${dryRun}`, body: {cells}}, matrixPreviewSchema);
