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

import type { User } from "next-auth";
import { fetchForInline } from "@/panel-api/mailbox/bff";

const SRC = /\bsrc="([^"]*)"/gi;
const API_IMAGE = /^(?:\/api(?:\/v1)?)?(\/mailbox\/(?:image\?[^\s"'<>]*|messages\/[A-Za-z0-9_\-.]+\/attachments\/[A-Za-z0-9_\-.%]+))$/;
const MAX_IMAGES = 40;
const MAX_IMAGE_BYTES = 5 * 1024 * 1024;
const MAX_TOTAL_BYTES = 24 * 1024 * 1024;
const CONCURRENCY = 6;

function decodeAttribute(value: string): string {
    return value.replace(/&amp;/g, '&').replace(/&#43;/g, '+').replace(/&#61;/g, '=').replace(/&#x2[fF];/g, '/');
}

async function load(user: User, apiPath: string, signal?: AbortSignal): Promise<string | null> {
    try {
        const response = await fetchForInline(user, apiPath, signal);
        const type = response.headers.get('content-type')?.split(';')[0].trim().toLowerCase() ?? '';
        if (!response.ok || !/^image\/(png|jpe?g|gif|webp|bmp|avif)$/.test(type)) {
            await response.body?.cancel();
            return null;
        }
        const buffer = Buffer.from(await response.arrayBuffer());
        if (buffer.length === 0 || buffer.length > MAX_IMAGE_BYTES) {
            return null;
        }
        return `data:${type};base64,${buffer.toString('base64')}`;
    } catch {
        return null;
    }
}

export async function inlineImages(html: string, user: User, signal?: AbortSignal): Promise<string> {
    const targets = new Map<string, string>();
    for (const match of html.matchAll(SRC)) {
        const raw = match[1];
        const apiPath = API_IMAGE.exec(decodeAttribute(raw))?.[1];
        if (apiPath && targets.size < MAX_IMAGES) {
            targets.set(raw, apiPath);
        }
    }
    if (targets.size === 0) {
        return html;
    }

    const entries = [...targets.entries()];
    const resolved = new Map<string, string | null>();
    let total = 0;
    let cursor = 0;
    const worker = async () => {
        while (cursor < entries.length) {
            const [raw, apiPath] = entries[cursor++];
            const data = await load(user, apiPath, signal);
            if (data && total + data.length <= MAX_TOTAL_BYTES * 1.4) {
                total += data.length;
                resolved.set(raw, data);
            } else {
                resolved.set(raw, null);
            }
        }
    };
    await Promise.all(Array.from({length: Math.min(CONCURRENCY, entries.length)}, worker));

    return html.replace(SRC, (whole, raw: string) => {
        if (!targets.has(raw)) {
            return whole;
        }
        const data = resolved.get(raw);
        return data ? `src="${data}"` : 'src=""';
    });
}
