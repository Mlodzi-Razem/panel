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
    AccessPreview,
    accessPreviewSchema,
    BodyResources,
    bodyResourcesSchema,
    LinkedResource,
    linkedResourceSchema,
    SyncReport,
    syncReportSchema,
    SyncResponse,
    syncResponseSchema,
} from "@/panel-api/members/bodyCompositionTypes";
import { ApiResult } from "@/panel-api/members/types";

export function getAccessPreview(bodyId: number, memberTypeId: number): Promise<ApiResult<AccessPreview>> {
    return apiCall({method: 'GET', path: `/bodies/${bodyId}/access-preview`, query: {memberTypeId}}, accessPreviewSchema);
}

export function getBodyResources(bodyId: number): Promise<ApiResult<BodyResources>> {
    return apiCall({method: 'GET', path: `/bodies/${bodyId}/resources`}, bodyResourcesSchema);
}

export function addLinkedResource(
    bodyId: number,
    body: { kind: string; address: string; label?: string },
): Promise<ApiResult<LinkedResource>> {
    return apiCall({method: 'POST', path: `/bodies/${bodyId}/linked-resources`, body}, linkedResourceSchema);
}

export function addChatChannel(bodyId: number, spaceName: string): Promise<ApiResult<unknown>> {
    return apiCall({method: 'POST', path: `/bodies/${bodyId}/chat-channels`, body: {spaceName}}, z.unknown());
}

export function removeChatChannel(bodyId: number, bindingId: number): Promise<ApiResult<unknown>> {
    return apiCall({method: 'DELETE', path: `/bodies/${bodyId}/chat-channels/${bindingId}`}, z.unknown());
}

export function removeLinkedResource(bodyId: number, resourceId: number): Promise<ApiResult<unknown>> {
    return apiCall({method: 'DELETE', path: `/bodies/${bodyId}/linked-resources/${resourceId}`}, z.unknown());
}

export function getSyncStatus(bodyId: number): Promise<ApiResult<SyncResponse>> {
    return apiCall({method: 'GET', path: `/bodies/${bodyId}/sync`}, syncResponseSchema);
}

export function getSyncReport(bodyId: number): Promise<ApiResult<SyncReport>> {
    return apiCall({method: 'POST', path: `/bodies/${bodyId}/sync/report`, body: {}}, syncReportSchema);
}

export function runSync(bodyId: number): Promise<ApiResult<SyncResponse>> {
    return apiCall({method: 'POST', path: `/bodies/${bodyId}/sync/run`, body: {}}, syncResponseSchema);
}
