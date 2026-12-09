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

import type { ChatMessage, ChatReaction, ChatSpace } from "@/panel-api/chat/types";

export type MessageGroup = { root: ChatMessage; replies: ChatMessage[] };

export type TextSegment = { text: string; href?: string };

const URL_PATTERN = /https?:\/\/[^\s<>"']+/g;
const TRAILING = /[.,;:!?)\]}]+$/;

export function timeOf(value: string | null | undefined): number {
    const parsed = value ? Date.parse(value) : NaN;
    return Number.isNaN(parsed) ? 0 : parsed;
}

export function segments(text: string): TextSegment[] {
    const out: TextSegment[] = [];
    let last = 0;
    for (const match of text.matchAll(URL_PATTERN)) {
        const start = match.index ?? 0;
        const raw = match[0];
        const url = raw.replace(TRAILING, '');
        if (start > last) {
            out.push({text: text.slice(last, start)});
        }
        out.push({text: url, href: url});
        last = start + url.length;
    }
    if (last < text.length) {
        out.push({text: text.slice(last)});
    }
    return out;
}

export function safeHref(href: string): string | null {
    try {
        const url = new URL(href);
        return url.protocol === 'http:' || url.protocol === 'https:' ? url.toString() : null;
    } catch {
        return null;
    }
}

export function formatTime(value: string | null | undefined, locale: string): string {
    const time = timeOf(value);
    if (!time) {
        return '';
    }
    const date = new Date(time);
    const now = new Date();
    const sameDay = date.toDateString() === now.toDateString();
    return sameDay
        ? date.toLocaleTimeString(locale, {hour: '2-digit', minute: '2-digit', timeZone: 'Europe/Warsaw'})
        : date.toLocaleString(locale, {day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit', timeZone: 'Europe/Warsaw'});
}

export function formatListTime(value: string | null | undefined, locale: string): string {
    const time = timeOf(value);
    if (!time) {
        return '';
    }
    const date = new Date(time);
    return date.toDateString() === new Date().toDateString()
        ? date.toLocaleTimeString(locale, {hour: '2-digit', minute: '2-digit', timeZone: 'Europe/Warsaw'})
        : date.toLocaleDateString(locale, {day: 'numeric', month: 'short', timeZone: 'Europe/Warsaw'});
}

export function groupMessages(messages: ChatMessage[]): MessageGroup[] {
    const unique = new Map<string, ChatMessage>();
    for (const message of messages) {
        unique.set(message.name, message);
    }
    const ordered = [...unique.values()].sort((a, b) => timeOf(a.createTime) - timeOf(b.createTime));
    const groups: MessageGroup[] = [];
    const byThread = new Map<string, MessageGroup>();
    for (const message of ordered) {
        const existing = message.threadReply && message.thread ? byThread.get(message.thread) : undefined;
        if (existing) {
            existing.replies.push(message);
            continue;
        }
        const group: MessageGroup = {root: message, replies: []};
        groups.push(group);
        if (message.thread) {
            byThread.set(message.thread, group);
        }
    }
    return groups;
}

export function mergeFirstPage(current: ChatMessage[], first: ChatMessage[]): ChatMessage[] {
    const names = new Set(first.map(message => message.name));
    const oldest = first.length > 0 ? Math.min(...first.map(message => timeOf(message.createTime))) : 0;
    const kept = current.filter(message => !names.has(message.name) && timeOf(message.createTime) < oldest);
    return [...kept, ...first];
}

export function applyReaction(reactions: ChatReaction[], emoji: string, add: boolean): ChatReaction[] {
    const found = reactions.some(reaction => reaction.emoji === emoji);
    if (add) {
        return found
            ? reactions.map(reaction => (reaction.emoji === emoji ? {...reaction, count: reaction.count + 1, mine: true} : reaction))
            : [...reactions, {emoji, count: 1, mine: true}];
    }
    return reactions
        .map(reaction => (reaction.emoji === emoji ? {...reaction, count: reaction.count - 1, mine: false} : reaction))
        .filter(reaction => reaction.count > 0);
}

export function mergeOlder(current: ChatMessage[], older: ChatMessage[]): ChatMessage[] {
    const names = new Set(current.map(message => message.name));
    return [...older.filter(message => !names.has(message.name)), ...current];
}

export function sortSpaces(spaces: ChatSpace[]): ChatSpace[] {
    return [...spaces].sort((a, b) => timeOf(b.lastActiveTime) - timeOf(a.lastActiveTime));
}

export function mergeSpaces(current: ChatSpace[], first: ChatSpace[]): ChatSpace[] {
    const names = new Set(first.map(space => space.name));
    return sortSpaces([...first, ...current.filter(space => !names.has(space.name))]);
}
