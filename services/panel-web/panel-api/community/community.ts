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

import { COMPOSABLE_KINDS, FEED_STATUSES, POST_KINDS, TABS } from "@/panel-api/community/community-constants";
export { COMPOSABLE_KINDS, FEED_STATUSES, POST_KINDS, TABS };

import { cache } from "react";
import * as z from "zod";
import { apiCall } from "@/panel-api/members/client";
import { chatModeSchema } from "@/panel-api/start/start";

export type PostKind = typeof POST_KINDS[number];
export type CommunityTab = typeof TABS[number];

const attachmentSchema = z.object({
    name: z.string(),
    contentName: z.string(),
    contentType: z.string(),
});

const reactionSchema = z.object({
    emoji: z.string(),
    count: z.number(),
});

export type CommunityAttachment = z.infer<typeof attachmentSchema>;
export type CommunityReaction = z.infer<typeof reactionSchema>;

const replySchema = z.object({
    id: z.string(),
    text: z.string(),
    authorLabel: z.string(),
    createdAt: z.string(),
    reactionCount: z.number(),
    attachments: z.array(attachmentSchema).default([]),
    reactions: z.array(reactionSchema).default([]),
});

export const threadSchema = z.object({
    id: z.string(),
    messageId: z.string(),
    kind: z.enum(POST_KINDS),
    topic: z.string().nullish(),
    text: z.string(),
    options: z.array(z.string()),
    authorLabel: z.string(),
    createdAt: z.string(),
    lastActivityAt: z.string(),
    replyCount: z.number(),
    reactionCount: z.number(),
    bestAnswer: z.object({replyId: z.string(), text: z.string(), authorLabel: z.string()}).nullish(),
    canMarkBestAnswer: z.boolean(),
    replies: z.array(replySchema),
    url: z.string(),
    attachments: z.array(attachmentSchema).default([]),
    reactions: z.array(reactionSchema).default([]),
});

export const feedSchema = z.object({
    status: z.enum(FEED_STATUSES),
    mode: chatModeSchema,
    binding: z.object({
        id: z.number(),
        provider: z.string(),
        displayName: z.string().nullish(),
        state: z.string(),
        driveFolderUrl: z.string().nullish(),
    }).nullish(),
    canCompose: z.boolean(),
    nativeReplies: z.boolean(),
    spaceUrl: z.string(),
    threads: z.array(threadSchema),
    sidebar: z.object({
        topics: z.array(z.object({topic: z.string(), threads: z.number()})),
        unanswered: z.array(threadSchema),
    }),
});

export const bindingSchema = z.object({
    id: z.number(),
    ownerKind: z.string(),
    ownerRef: z.string(),
    purpose: z.string(),
    provider: z.string(),
    spaceName: z.string().nullish(),
    displayName: z.string().nullish(),
    membershipGroup: z.string().nullish(),
    driveFolderUrl: z.string().nullish(),
    state: z.string(),
    missingSince: z.string().nullish(),
    lastSeenAt: z.string().nullish(),
    lastErrorCode: z.string().nullish(),
    spaceUrl: z.string().nullish(),
});

export type ChatBinding = z.infer<typeof bindingSchema>;

export type CommunityThread = z.infer<typeof threadSchema>;
export type CommunityFeed = z.infer<typeof feedSchema>;

export const getCommunityFeed = cache((tab: CommunityTab) =>
    apiCall({method: 'GET', path: '/community/threads', query: {tab}}, feedSchema));

export type CreateThreadInput = {
    kind: string;
    topic?: string;
    text: string;
    options?: string[];
};

export const createCommunityThread = (input: CreateThreadInput) =>
    apiCall({method: 'POST', path: '/community/threads', body: input}, threadSchema);

export const markBestAnswer = (threadId: string, replyId: string) =>
    apiCall({method: 'POST', path: '/community/best-answer', body: {threadId, replyId}}, z.unknown());

export const clearBestAnswer = (threadId: string) =>
    apiCall({method: 'DELETE', path: '/community/best-answer', query: {threadId}}, z.unknown());

export const replyInThread = (threadId: string, text: string) =>
    apiCall({method: 'POST', path: '/community/replies', body: {threadId, text}}, z.unknown());

export const reactToMessage = (messageId: string, emoji: string) =>
    apiCall({method: 'POST', path: '/community/reactions', body: {messageId, emoji}}, z.unknown());

export const listBindings = () => apiCall({method: 'GET', path: '/community/bindings'}, z.array(bindingSchema));

export type ConnectInput = {
    ownerKind: string;
    ownerRef: string;
    purpose: string;
    provider: string;
    spaceName?: string;
    membershipGroup?: string;
    driveFolderUrl?: string;
};

export const connectBinding = (input: ConnectInput) =>
    apiCall({method: 'POST', path: '/community/bindings', body: input}, bindingSchema);

export const listNationalChannels = () =>
    apiCall({method: 'GET', path: '/community/channels'}, z.array(bindingSchema));

export const connectNationalChannel = (spaceName: string) =>
    apiCall({method: 'POST', path: '/community/channels', body: {spaceName}}, bindingSchema);

export const archiveNationalChannel = (id: number) =>
    apiCall({method: 'DELETE', path: `/community/channels/${id}`}, z.unknown());

export const reconnectBinding = (id: number, spaceName: string) =>
    apiCall({method: 'POST', path: `/community/bindings/${id}/reconnect`, body: {spaceName}}, bindingSchema);

export const updateBinding = (id: number, input: {membershipGroup?: string; driveFolderUrl?: string}) =>
    apiCall({method: 'PUT', path: `/community/bindings/${id}`, body: input}, bindingSchema);

export const archiveBinding = (id: number) =>
    apiCall({method: 'POST', path: `/community/bindings/${id}/archive`}, bindingSchema);

export const switchBindingToNative = (id: number) =>
    apiCall({method: 'POST', path: `/community/bindings/${id}/switch-native`}, bindingSchema);

export const importBindingHistory = (id: number) =>
    apiCall({method: 'POST', path: `/community/bindings/${id}/import-history`}, z.object({messages: z.number()}));
