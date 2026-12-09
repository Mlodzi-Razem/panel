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
import { apiCall, apiMultipartCall } from "@/panel-api/members/client";
import {
    contactsSchema,
    draftResultSchema,
    grantSchema,
    labelSchema,
    senderSchema,
    sharedMailboxSchema,
    sendResultSchema,
    threadPageSchema,
    threadSchema,
    unreadSchema,
    type ComposeBody,
    type ModifyBody,
} from "@/panel-api/mailbox/types";

export const listLabels = () =>
    apiCall({method: 'GET', path: '/mailbox/labels'}, z.array(labelSchema));

export const listSharedMailboxes = () =>
    apiCall({method: 'GET', path: '/mailbox/shared'}, z.array(sharedMailboxSchema));

export const listSenders = () =>
    apiCall({method: 'GET', path: '/mailbox/senders'}, z.array(senderSchema));

export const listThreads = (query: Record<string, string>) =>
    apiCall({method: 'GET', path: '/mailbox/threads', query}, threadPageSchema);

export const getThread = (id: string, showImages: boolean) =>
    apiCall({
        method: 'GET',
        path: `/mailbox/threads/${encodeURIComponent(id)}`,
        query: showImages ? {images: 'show'} : undefined,
    }, threadSchema);

export const modifyThread = (id: string, body: ModifyBody) =>
    apiCall({method: 'POST', path: `/mailbox/threads/${encodeURIComponent(id)}/modify`, body}, z.unknown());

export const trashThread = (id: string, undo: boolean) =>
    apiCall({method: 'POST', path: `/mailbox/threads/${encodeURIComponent(id)}/${undo ? 'untrash' : 'trash'}`},
        z.unknown());

export const unreadCount = () =>
    apiCall({method: 'GET', path: '/mailbox/unread'}, unreadSchema);

export const searchContacts = (q: string) =>
    apiCall({method: 'GET', path: '/mailbox/contacts', query: {q}}, contactsSchema);

export const sendMessage = (body: FormData) =>
    apiMultipartCall('/mailbox/send', body, sendResultSchema);

export const createDraft = (body: ComposeBody) =>
    apiCall({method: 'POST', path: '/mailbox/drafts', body}, draftResultSchema);

export const updateDraft = (id: string, body: ComposeBody) =>
    apiCall({method: 'PUT', path: `/mailbox/drafts/${encodeURIComponent(id)}`, body}, draftResultSchema);

export const getDraftOfMessage = (messageId: string) =>
    apiCall({method: 'GET', path: `/mailbox/drafts/by-message/${encodeURIComponent(messageId)}`}, draftResultSchema);

export const deleteDraft = (id: string) =>
    apiCall({method: 'DELETE', path: `/mailbox/drafts/${encodeURIComponent(id)}`}, z.unknown());

export const getGoogleGrant = () =>
    apiCall({method: 'GET', path: '/me/google-grant'}, grantSchema);

export const revokeGoogleGrant = () =>
    apiCall({method: 'DELETE', path: '/me/google-grant'}, z.unknown());
