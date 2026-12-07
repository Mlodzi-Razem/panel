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

import {context} from "@opentelemetry/api";
import {suppressTracing} from "@opentelemetry/core";
import * as z from "zod";
import env from "@/config/env";

const ACTIVATION_PATH = "/public/account-activation" as const;

const offerSchema = z.object({address: z.string()});

const errorBodySchema = z.object({code: z.string()});

export type ActivationOffer =
    | {kind: "offer"; address: string}
    | {kind: "unavailable"}
    | {kind: "error"};

export type ActivationOutcome =
    | {kind: "done"; address: string}
    | {kind: "unavailable"}
    | {kind: "tooShort"}
    | {kind: "invalid"}
    | {kind: "error"};

function url(token: string): string {
    const base = env.PANEL_API_URL.endsWith("/") ? env.PANEL_API_URL.slice(0, -1) : env.PANEL_API_URL;
    return `${base}${ACTIVATION_PATH}/${encodeURIComponent(token)}`;
}

async function publicFetch(token: string, init?: RequestInit): Promise<Response> {
    return context.with(suppressTracing(context.active()), () => fetch(url(token), {
        ...init,
        cache: "no-store",
    }));
}

async function readCode(response: Response): Promise<string | null> {
    try {
        return errorBodySchema.parse(await response.json()).code;
    } catch {
        return null;
    }
}

export async function getActivationOffer(token: string): Promise<ActivationOffer> {
    let response: Response;
    try {
        response = await publicFetch(token, {headers: {Accept: "application/json"}});
    } catch {
        return {kind: "error"};
    }
    if (response.status === 404) {
        return {kind: "unavailable"};
    }
    if (!response.ok) {
        return {kind: "error"};
    }
    const parsed = offerSchema.safeParse(await response.json());
    return parsed.success ? {kind: "offer", address: parsed.data.address} : {kind: "error"};
}

export async function activateAccount(token: string, password: string): Promise<ActivationOutcome> {
    let response: Response;
    try {
        response = await publicFetch(token, {
            method: "POST",
            headers: {Accept: "application/json", "Content-Type": "application/json"},
            body: JSON.stringify({password}),
        });
    } catch {
        return {kind: "error"};
    }
    if (response.ok) {
        const parsed = offerSchema.safeParse(await response.json());
        return parsed.success ? {kind: "done", address: parsed.data.address} : {kind: "error"};
    }
    if (response.status === 404) {
        return {kind: "unavailable"};
    }
    const code = await readCode(response);
    if (code === "PASSWORD_TOO_SHORT") {
        return {kind: "tooShort"};
    }
    if (code === "PASSWORD_INVALID") {
        return {kind: "invalid"};
    }
    return {kind: "error"};
}
