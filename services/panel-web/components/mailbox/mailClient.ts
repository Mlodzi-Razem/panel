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

import type {
    DraftResult,
    GrantInfo,
    MailContact,
    MailLabel,
    MailSender,
    MailThread,
    SendResult,
    SharedMailbox,
    ThreadPage,
} from "@/panel-api/mailbox/types";

export class MailError extends Error {
    readonly status: number;
    readonly code: string;

    constructor(status: number, code: string) {
        super(code);
        this.status = status;
        this.code = code;
    }
}

export type ComposePayload = {
    to: string[];
    cc: string[];
    bcc: string[];
    subject: string;
    html: string;
    text: string;
    threadId?: string;
    inReplyTo?: string;
    references?: string;
    draftId?: string;
    from?: string;
    keep?: { messageId: string; attachmentId: string }[];
};

const BASE = '/api/poczta';

async function request<T>(path: string, init?: RequestInit): Promise<T> {
    let response: Response;
    try {
        response = await fetch(`${BASE}${path}`, {...init, cache: 'no-store', credentials: 'same-origin'});
    } catch (error) {
        if (error instanceof DOMException && error.name === 'AbortError') {
            throw error;
        }
        throw new MailError(0, 'NETWORK');
    }
    if (!response.ok) {
        let code = `HTTP_${response.status}`;
        try {
            const body = await response.json() as { error?: { code?: string } };
            code = body.error?.code ?? code;
        } catch {
            code = `HTTP_${response.status}`;
        }
        throw new MailError(response.status, code);
    }
    if (response.status === 204) {
        return undefined as T;
    }
    return await response.json() as T;
}

function json(method: string, body: object): RequestInit {
    return {method, headers: {'Content-Type': 'application/json'}, body: JSON.stringify(body)};
}

export const fetchLabels = (signal?: AbortSignal) => request<MailLabel[]>('/labels', {signal});

export const fetchShared = (signal?: AbortSignal) => request<SharedMailbox[]>('/shared', {signal});

export const fetchSenders = (signal?: AbortSignal) => request<MailSender[]>('/senders', {signal});

export const fetchThreads = (
    params: { label: string; q: string; pageToken?: string | null }, signal?: AbortSignal,
) => {
    const query = new URLSearchParams({label: params.label, size: '40'});
    if (params.q) {
        query.set('q', params.q);
    }
    if (params.pageToken) {
        query.set('pageToken', params.pageToken);
    }
    return request<ThreadPage>(`/threads?${query}`, {signal});
};

export const fetchThread = (id: string, showImages: boolean, signal?: AbortSignal) =>
    request<MailThread>(`/threads/${encodeURIComponent(id)}${showImages ? '?images=show' : ''}`, {signal});

export const modifyThread = (id: string, addLabelIds: string[], removeLabelIds: string[]) =>
    request<void>(`/threads/${encodeURIComponent(id)}/modify`, json('POST', {addLabelIds, removeLabelIds}));

export const trashThread = (id: string, undo = false) =>
    request<void>(`/threads/${encodeURIComponent(id)}/trash${undo ? '?undo=1' : ''}`, {method: 'POST'});

export const fetchContacts = (q: string, signal?: AbortSignal) =>
    request<MailContact[]>(`/contacts?q=${encodeURIComponent(q)}`, {signal});

export const fetchUnread = () => request<{ inbox: number }>('/unread');

export const sendMail = (payload: ComposePayload, files: File[]) => {
    const form = new FormData();
    form.set('message', JSON.stringify(payload));
    for (const file of files) {
        form.append('attachments', file, file.name);
    }
    return request<SendResult>('/send', {method: 'POST', body: form});
};

export const saveDraft = (payload: ComposePayload, draftId: string | null) =>
    draftId
        ? request<DraftResult>(`/drafts/${encodeURIComponent(draftId)}`, json('PUT', payload))
        : request<DraftResult>('/drafts', json('POST', payload));

export const fetchDraftOfMessage = (messageId: string) =>
    request<DraftResult>(`/drafts/by-message/${encodeURIComponent(messageId)}`);

export const discardDraft = (draftId: string) =>
    request<void>(`/drafts/${encodeURIComponent(draftId)}`, {method: 'DELETE'});

export const fetchGrant = () => request<GrantInfo>('/grant');

export const revokeGrant = () => request<void>('/grant', {method: 'DELETE'});

export const attachmentUrl = (messageId: string, attachmentId: string) =>
    `${BASE}/messages/${encodeURIComponent(messageId)}/attachments/${encodeURIComponent(attachmentId)}`;
