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

import type { ChatMessage, ChatMessagePage, ChatReactionDetail, ChatSpacePage, ChatTeams } from "@/panel-api/chat/types";
import type { MailContact } from "@/panel-api/mailbox/types";
import { toRef } from "@/panel-api/chat/refs";

export class ChatError extends Error {
    readonly status: number;
    readonly code: string;

    constructor(status: number, code: string) {
        super(code);
        this.status = status;
        this.code = code;
    }
}

const BASE = '/api/czat';

async function request<T>(path: string, init?: RequestInit): Promise<T> {
    let response: Response;
    try {
        response = await fetch(`${BASE}${path}`, {...init, cache: 'no-store', credentials: 'same-origin'});
    } catch (error) {
        if (error instanceof DOMException && error.name === 'AbortError') {
            throw error;
        }
        throw new ChatError(0, 'NETWORK');
    }
    if (!response.ok) {
        let code = `HTTP_${response.status}`;
        try {
            const body = await response.json() as { error?: { code?: string } };
            code = body.error?.code ?? code;
        } catch {
            code = `HTTP_${response.status}`;
        }
        throw new ChatError(response.status, code);
    }
    if (response.status === 204) {
        return undefined as T;
    }
    return await response.json() as T;
}

function json(method: string, body?: object): RequestInit {
    return body
        ? {method, headers: {'Content-Type': 'application/json'}, body: JSON.stringify(body)}
        : {method};
}

export const fetchSpaces = (pageToken?: string | null, signal?: AbortSignal) =>
    request<ChatSpacePage>(`/spaces${pageToken ? `?pageToken=${encodeURIComponent(pageToken)}` : ''}`, {signal});

export const fetchTeams = (spaces: string[], signal?: AbortSignal) =>
    request<ChatTeams>('/teams', {...json('POST', {spaces}), signal});

export const fetchMessages = (space: string, pageToken?: string | null, signal?: AbortSignal) =>
    request<ChatMessagePage>(
        `/spaces/${toRef(space)}/messages${pageToken ? `?pageToken=${encodeURIComponent(pageToken)}` : ''}`, {signal});

export type SendOptions = {
    thread?: string;
    quote?: string;
    files?: File[];
};

export function sendMessage(space: string, text: string, options: SendOptions = {}): Promise<ChatMessage> {
    const {thread, quote, files} = options;
    const payload = {text, ...(thread ? {thread} : {}), ...(quote ? {quote} : {})};
    if (!files || files.length === 0) {
        return request<ChatMessage>(`/spaces/${toRef(space)}/messages`, json('POST', payload));
    }
    const form = new FormData();
    form.set('message', new Blob([JSON.stringify(payload)], {type: 'application/json'}));
    for (const file of files) {
        form.append('files', file, file.name);
    }
    return request<ChatMessage>(`/spaces/${toRef(space)}/messages`, {method: 'POST', body: form});
}

export const editMessage = (message: string, text: string) =>
    request<ChatMessage>(`/messages/${toRef(message)}`, json('PATCH', {text}));

export const removeMessage = (message: string) =>
    request<void>(`/messages/${toRef(message)}`, json('DELETE'));

export const fetchReactions = (message: string) =>
    request<ChatReactionDetail[]>(`/messages/${toRef(message)}/reactions`);

export const addReaction = (message: string, emoji: string) =>
    request<void>(`/messages/${toRef(message)}/reactions`, json('POST', {emoji}));

export const removeReaction = (message: string, emoji: string) =>
    request<void>(`/messages/${toRef(message)}/reactions?emoji=${encodeURIComponent(emoji)}`, json('DELETE'));

export const markRead = (space: string) =>
    request<void>(`/spaces/${toRef(space)}/read`, json('POST'));

export const openDirect = (email: string) =>
    request<{ space: string }>('/direct', json('POST', {email}));

export const fetchPeople = (q: string, signal?: AbortSignal) =>
    request<MailContact[]>(`/people?q=${encodeURIComponent(q)}`, {signal});

export const attachmentUrl = (attachment: string) => `${BASE}/attachments/${toRef(attachment)}`;
