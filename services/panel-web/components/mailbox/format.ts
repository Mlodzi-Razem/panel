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

import type { MailAddress, MailLabel } from "@/panel-api/mailbox/types";

export const SYSTEM_FOLDERS = ['INBOX', 'SENT', 'DRAFT', 'STARRED', 'IMPORTANT', 'SPAM', 'TRASH'] as const;
export type SystemFolder = typeof SYSTEM_FOLDERS[number];

export const SHARED_PREFIX = 'shared:';
export const ALL_MAIL = 'ALL';

export function sharedQuery(address: string): string {
    return `(to:${address} OR from:${address} OR cc:${address} OR deliveredto:${address}) -in:spam -in:trash`;
}

export function isSystemFolder(id: string): id is SystemFolder {
    return (SYSTEM_FOLDERS as readonly string[]).includes(id);
}

export function sortedLabels(labels: MailLabel[]): { system: MailLabel[]; user: MailLabel[] } {
    const system = SYSTEM_FOLDERS
        .map(id => labels.find(label => label.id === id))
        .filter((label): label is MailLabel => label !== undefined);
    const user = labels
        .filter(label => label.type.toUpperCase() === 'USER' && !isSystemFolder(label.id))
        .sort((a, b) => a.name.localeCompare(b.name));
    return {system, user};
}

export function displayName(address: MailAddress | null | undefined): string {
    if (!address) {
        return '';
    }
    return address.name?.trim() || address.email;
}

export function formatAddress(address: MailAddress): string {
    return address.name?.trim() ? `${address.name.trim()} <${address.email}>` : address.email;
}

export function sameAddress(a: string, b: string): boolean {
    return a.trim().toLowerCase() === b.trim().toLowerCase();
}

export function formatListDate(value: string | null | undefined, locale: string): string {
    if (!value) {
        return '';
    }
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) {
        return '';
    }
    const now = new Date();
    if (date.toDateString() === now.toDateString()) {
        return date.toLocaleTimeString(locale, {hour: '2-digit', minute: '2-digit', timeZone: 'Europe/Warsaw'});
    }
    if (date.getFullYear() === now.getFullYear()) {
        return date.toLocaleDateString(locale, {day: 'numeric', month: 'short', timeZone: 'Europe/Warsaw'});
    }
    return date.toLocaleDateString(locale, {day: '2-digit', month: '2-digit', year: 'numeric', timeZone: 'Europe/Warsaw'});
}

export function formatFullDate(value: string | null | undefined, locale: string): string {
    if (!value) {
        return '';
    }
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) {
        return '';
    }
    return date.toLocaleString(locale, {dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Warsaw'});
}

export function formatSize(bytes: number): string {
    if (bytes < 1024) {
        return `${bytes} B`;
    }
    if (bytes < 1024 * 1024) {
        return `${Math.round(bytes / 1024)} KB`;
    }
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export function escapeHtml(value: string): string {
    return value
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;');
}

export function textToHtml(value: string): string {
    return escapeHtml(value).replace(/\r?\n/g, '<br>');
}

export function htmlToText(html: string): string {
    const doc = new DOMParser().parseFromString(html, 'text/html');
    return doc.body.textContent ?? '';
}

export const EMAIL_PATTERN = /^[^\s@<>,;]+@[^\s@<>,;]+\.[^\s@<>,;]+$/;

export function parseRecipients(value: string): string[] {
    return value
        .split(/[,;\s]+/)
        .map(part => part.replace(/^<|>$/g, '').trim())
        .filter(part => part.length > 0);
}

export const CONTENT_SECURITY_POLICY = "default-src 'none'; img-src 'self' data:; style-src 'unsafe-inline'";

export function buildSrcDoc(html: string): string {
    return `<!doctype html><html><head><meta http-equiv="Content-Security-Policy" content="${CONTENT_SECURITY_POLICY}">`
        + `<base target="_blank"><meta name="viewport" content="width=device-width, initial-scale=1">`
        + `<style>html{color-scheme:light}body{margin:0;padding:12px 16px;font:14px/1.5 system-ui,sans-serif;color:#18131a;background:#fff;overflow-wrap:anywhere}`
        + `img{max-width:100%;height:auto}table{max-width:100%}blockquote{margin:0 0 0 .5em;padding-left:1em;border-left:3px solid #d6d0d8;color:#4f4653}</style>`
        + `</head><body>${html}</body></html>`;
}
