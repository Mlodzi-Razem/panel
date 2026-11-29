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

import * as z from "zod";
import { denyUnlessSignedIn, fail, idSchema, invalid } from "@/app/actions/common";
import {
    createDashboard,
    deleteDashboard,
    duplicateDashboard,
    getWidgetData,
    updateDashboard,
} from "@/panel-api/finance/cockpit";
import { Dashboard, tileSchema, WidgetData } from "@/panel-api/finance/types";
import { ActionResult } from "@/panel-api/members/types";

// Permissions, the widget catalog and every rule are enforced by the API; these actions only shape the requests.

const nameSchema = z.string().trim().min(1).max(80);
const layoutSchema = z.array(tileSchema).max(60);
const paramsSchema = z.record(z.string().max(40), z.string().max(200));

export async function widgetDataAction(widget: string, params: Record<string, string>):
    Promise<ActionResult<WidgetData>> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const parsed = paramsSchema.safeParse(params);
    if (!parsed.success || !/^[A-Za-z]{1,32}$/.test(widget)) {
        return invalid('params');
    }
    const result = await getWidgetData(widget, parsed.data);
    return result.ok ? {ok: true, data: result.data} : fail(result.error);
}

export async function saveDashboardAction(id: number, layout: unknown, name?: string):
    Promise<ActionResult<Dashboard>> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const tiles = layoutSchema.safeParse(layout);
    const clean = name === undefined ? undefined : nameSchema.safeParse(name);
    if (!idSchema.safeParse(id).success || !tiles.success || (clean && !clean.success)) {
        return invalid('layout');
    }
    const result = await updateDashboard(id, {layout: tiles.data, ...(clean?.success ? {name: clean.data} : {})});
    return result.ok ? {ok: true, data: result.data} : fail(result.error);
}

export async function createDashboardAction(name: string, shared: boolean): Promise<ActionResult<Dashboard>> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const clean = nameSchema.safeParse(name);
    if (!clean.success) {
        return invalid('name');
    }
    const result = await createDashboard(clean.data, shared, []);
    return result.ok ? {ok: true, data: result.data} : fail(result.error);
}

export async function duplicateDashboardAction(id: number, name: string, shared: boolean):
    Promise<ActionResult<Dashboard>> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const clean = nameSchema.safeParse(name);
    if (!idSchema.safeParse(id).success || !clean.success) {
        return invalid('name');
    }
    const result = await duplicateDashboard(id, clean.data, shared);
    return result.ok ? {ok: true, data: result.data} : fail(result.error);
}

export async function deleteDashboardAction(id: number): Promise<ActionResult> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    if (!idSchema.safeParse(id).success) {
        return invalid('id');
    }
    const result = await deleteDashboard(id);
    return result.ok ? {ok: true} : fail(result.error);
}
