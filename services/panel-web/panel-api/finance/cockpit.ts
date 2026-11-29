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
    arrearsSchema,
    byCategorySchema,
    catalogSchema,
    collectionSchema,
    dashboardSchema,
    isWidgetType,
    missingSchema,
    seriesSchema,
    statSchema,
    tableSchema,
    Tile,
    WidgetData,
    WidgetType,
} from "@/panel-api/finance/types";
import { ApiResult } from "@/panel-api/members/types";

export const getCockpitCatalog = () =>
    apiCall({method: 'GET', path: '/finance/cockpit/catalog'}, catalogSchema);

export const listDashboards = () =>
    apiCall({method: 'GET', path: '/finance/cockpit/dashboards'}, z.array(dashboardSchema));

export const getDashboard = (id: number) =>
    apiCall({method: 'GET', path: `/finance/cockpit/dashboards/${id}`}, dashboardSchema);

export const createDashboard = (name: string, shared: boolean, layout: Tile[]) =>
    apiCall({method: 'POST', path: '/finance/cockpit/dashboards', body: {name, shared, layout}}, dashboardSchema);

export const updateDashboard = (id: number, change: { name?: string; layout?: Tile[] }) =>
    apiCall({method: 'PATCH', path: `/finance/cockpit/dashboards/${id}`, body: change}, dashboardSchema);

export const duplicateDashboard = (id: number, name: string, shared: boolean) =>
    apiCall({method: 'POST', path: `/finance/cockpit/dashboards/${id}/duplicate`, body: {name, shared}},
        dashboardSchema);

export const deleteDashboard = (id: number) =>
    apiCall({method: 'DELETE', path: `/finance/cockpit/dashboards/${id}`}, z.unknown());

/** Data of one tile; the API validates the parameters against its catalog again. */
export async function getWidgetData(widget: string, params: Record<string, string>): Promise<ApiResult<WidgetData>> {
    if (!isWidgetType(widget)) {
        return {ok: false, error: {status: 400, code: 'TILE_WIDGET_UNKNOWN', message: 'Unknown widget type'}};
    }
    const path = `/finance/cockpit/data/${widget}`;
    const wrap = <T, K extends WidgetType>(kind: K, result: ApiResult<T>): ApiResult<WidgetData> =>
        result.ok ? {ok: true, data: {widget: kind, data: result.data} as WidgetData} : result;

    switch (widget) {
        case 'stat':
            return wrap(widget, await apiCall({method: 'GET', path, query: params}, statSchema));
        case 'timeseries':
            return wrap(widget, await apiCall({method: 'GET', path, query: params}, seriesSchema));
        case 'byCategory':
            return wrap(widget, await apiCall({method: 'GET', path, query: params}, byCategorySchema));
        case 'table':
            return wrap(widget, await apiCall({method: 'GET', path, query: params}, tableSchema));
        case 'collection':
            return wrap(widget, await apiCall({method: 'GET', path, query: params}, collectionSchema));
        case 'arrearsByDistrict':
            return wrap(widget, await apiCall({method: 'GET', path, query: params}, arrearsSchema));
        case 'documentsMissing':
            return wrap(widget, await apiCall({method: 'GET', path, query: params}, missingSchema));
    }
}
