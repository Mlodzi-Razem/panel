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
import { contactsSchema } from "@/panel-api/mailbox/types";
import {
    directResultSchema,
    messagePageSchema,
    reactionDetailsSchema,
    messageSchema,
    spacePageSchema,
    teamsSchema,
    type DirectBody,
    type EditBody,
    type PostBody,
    type TeamsBody,
} from "@/panel-api/chat/types";

export const listSpaces = (query: Record<string, string>) =>
    apiCall({method: 'GET', path: '/chat/spaces', query}, spacePageSchema);

export const listTeams = (body: TeamsBody) =>
    apiCall({method: 'POST', path: '/chat/teams', body}, teamsSchema);

export const listMessages = (space: string, query: Record<string, string>) =>
    apiCall({method: 'GET', path: `/chat/spaces/${encodeURIComponent(space)}/messages`, query}, messagePageSchema);

export const postMessage = (space: string, body: PostBody) =>
    apiCall({method: 'POST', path: `/chat/spaces/${encodeURIComponent(space)}/messages`, body}, messageSchema);

export const postMessageWithFiles = (space: string, body: FormData) =>
    apiMultipartCall(`/chat/spaces/${encodeURIComponent(space)}/messages`, body, messageSchema);

export const editMessage = (message: string, body: EditBody) =>
    apiCall({method: 'PATCH', path: `/chat/messages/${encodeURIComponent(message)}`, body}, messageSchema);

export const deleteMessage = (message: string) =>
    apiCall({method: 'DELETE', path: `/chat/messages/${encodeURIComponent(message)}`}, z.unknown());

export const listReactions = (message: string) =>
    apiCall({method: 'GET', path: `/chat/messages/${encodeURIComponent(message)}/reactions`}, reactionDetailsSchema);

export const addReaction = (message: string, emoji: string) =>
    apiCall({method: 'POST', path: `/chat/messages/${encodeURIComponent(message)}/reactions`, body: {emoji}}, z.unknown());

export const removeReaction = (message: string, emoji: string) =>
    apiCall({
        method: 'DELETE',
        path: `/chat/messages/${encodeURIComponent(message)}/reactions`,
        query: {emoji},
    }, z.unknown());

export const markSpaceRead = (space: string) =>
    apiCall({method: 'POST', path: `/chat/spaces/${encodeURIComponent(space)}/read`}, z.unknown());

export const openDirect = (body: DirectBody) =>
    apiCall({method: 'POST', path: '/chat/direct', body}, directResultSchema);

export const listPeople = (q: string) =>
    apiCall({method: 'GET', path: '/chat/people', query: {q}}, contactsSchema);
