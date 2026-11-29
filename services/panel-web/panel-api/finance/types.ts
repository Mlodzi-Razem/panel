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

export const WIDGET_TYPES = [
    'stat', 'timeseries', 'byCategory', 'table', 'collection', 'arrearsByDistrict', 'documentsMissing',
] as const;
export type WidgetType = typeof WIDGET_TYPES[number];

export function isWidgetType(value: string): value is WidgetType {
    return (WIDGET_TYPES as readonly string[]).includes(value);
}

export const paramSpecSchema = z.object({
    name: z.string(),
    type: z.enum(['ENUM', 'INT', 'IDS', 'ID']),
    required: z.boolean(),
    values: z.array(z.string()),
    defaultValue: z.string().nullish(),
    min: z.number().nullish(),
    max: z.number().nullish(),
});
export type ParamSpec = z.infer<typeof paramSpecSchema>;

export const widgetSpecSchema = z.object({
    type: z.string(),
    params: z.array(paramSpecSchema),
    defaultWidth: z.number(),
    defaultHeight: z.number(),
});
export type WidgetSpec = z.infer<typeof widgetSpecSchema>;

export const categorySchema = z.object({
    id: z.number(),
    code: z.string(),
    name: z.string(),
    direction: z.enum(['INCOME', 'EXPENSE']),
    active: z.boolean(),
});
export type FinanceCategory = z.infer<typeof categorySchema>;

export const catalogSchema = z.object({
    widgets: z.array(widgetSpecSchema),
    ranges: z.array(z.string()),
    granularities: z.array(z.string()),
    gridColumns: z.number(),
    maxTiles: z.number(),
    maxTileHeight: z.number(),
    maxTitleLength: z.number(),
    categories: z.array(categorySchema),
});
export type Catalog = z.infer<typeof catalogSchema>;

export const tileSchema = z.object({
    id: z.string(),
    widget: z.string(),
    title: z.string().nullish(),
    params: z.record(z.string(), z.string()),
    x: z.number(),
    y: z.number(),
    w: z.number(),
    h: z.number(),
});
export type Tile = z.infer<typeof tileSchema>;

export const dashboardSchema = z.object({
    id: z.number(),
    name: z.string(),
    shared: z.boolean(),
    defaultDashboard: z.boolean(),
    ownedByViewer: z.boolean(),
    editable: z.boolean(),
    updatedAt: z.string(),
    layout: z.array(tileSchema),
});
export type Dashboard = z.infer<typeof dashboardSchema>;

const money = z.string();

export const statSchema = z.object({
    metric: z.string(),
    unit: z.enum(['MONEY', 'PERCENT', 'COUNT']),
    value: z.string(),
    previous: z.string().nullish(),
    change: z.string().nullish(),
    from: z.string(),
    to: z.string(),
});
export type StatData = z.infer<typeof statSchema>;

export const seriesSchema = z.object({
    series: z.string(),
    unit: z.string(),
    granularity: z.enum(['MONTH', 'QUARTER', 'YEAR']),
    points: z.array(z.object({period: z.string(), value: money})),
});
export type SeriesData = z.infer<typeof seriesSchema>;

export const byCategorySchema = z.object({
    direction: z.enum(['INCOME', 'EXPENSE']),
    total: money,
    items: z.array(z.object({
        categoryId: z.number().nullish(),
        code: z.string(),
        name: z.string().nullish(),
        amount: money,
        share: z.string(),
    })),
});
export type ByCategoryData = z.infer<typeof byCategorySchema>;

export const tableSchema = z.object({
    dataset: z.enum(['LARGEST_EXPENSES', 'DOCUMENTS']),
    columns: z.array(z.object({key: z.string(), type: z.enum(['TEXT', 'MONEY', 'DATE', 'BOOLEAN'])})),
    rows: z.array(z.record(z.string(), z.union([z.string(), z.boolean(), z.null()]))),
});
export type TableData = z.infer<typeof tableSchema>;

export const collectionSchema = z.object({
    expected: money,
    collected: money,
    rate: z.string().nullish(),
    granularity: z.enum(['MONTH', 'QUARTER', 'YEAR']),
    points: z.array(z.object({period: z.string(), expected: money, collected: money, rate: z.string().nullish()})),
});
export type CollectionData = z.infer<typeof collectionSchema>;

export const arrearsSchema = z.object({
    total: money,
    items: z.array(z.object({
        districtId: z.number().nullish(),
        districtName: z.string().nullish(),
        members: z.number(),
        months: z.number(),
        amount: money,
    })),
});
export type ArrearsData = z.infer<typeof arrearsSchema>;

export const missingSchema = z.object({
    count: z.number(),
    total: money,
    items: z.array(z.object({
        date: z.string(),
        kind: z.enum(['BANK', 'CASH']),
        amount: money,
        category: z.string().nullish(),
        counterparty: z.string().nullish(),
    })),
});
export type MissingData = z.infer<typeof missingSchema>;

export type WidgetData =
    | { widget: 'stat'; data: StatData }
    | { widget: 'timeseries'; data: SeriesData }
    | { widget: 'byCategory'; data: ByCategoryData }
    | { widget: 'table'; data: TableData }
    | { widget: 'collection'; data: CollectionData }
    | { widget: 'arrearsByDistrict'; data: ArrearsData }
    | { widget: 'documentsMissing'; data: MissingData };
