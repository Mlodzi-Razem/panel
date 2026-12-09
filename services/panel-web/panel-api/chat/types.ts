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

export const SPACE_TYPES = ['SPACE', 'GROUP_CHAT', 'DIRECT_MESSAGE'] as const;

export const spaceSchema = z.object({
    name: z.string(),
    displayName: z.string().nullish().transform(value => value ?? ''),
    type: z.enum(SPACE_TYPES).catch('SPACE'),
    lastActiveTime: z.string().nullish(),
    unread: z.boolean().default(false),
});

export const spacePageSchema = z.object({
    spaces: z.array(spaceSchema).default([]),
    nextPageToken: z.string().nullish(),
});

export const teamChannelSchema = z.object({
    space: z.string(),
    name: z.string().nullish().transform(value => value ?? ''),
});

export const teamSchema = z.object({
    key: z.string(),
    kind: z.string().default('BODY'),
    bodyId: z.number().nullish(),
    name: z.string().nullish().transform(value => value ?? ''),
    shortName: z.string().nullish().transform(value => value ?? ''),
    accessCount: z.number().nullish(),
    driveUrl: z.string().nullish(),
    channels: z.array(teamChannelSchema).default([]),
});

export const teamsSchema = z.object({
    teams: z.array(teamSchema).default([]),
});

export const senderSchema = z.object({
    name: z.string().default(''),
    displayName: z.string().nullish().transform(value => value ?? ''),
    type: z.string().default('HUMAN'),
});

export const attachmentSchema = z.object({
    name: z.string(),
    contentName: z.string().nullish().transform(value => value ?? ''),
    contentType: z.string().nullish().transform(value => value ?? 'application/octet-stream'),
});

export const reactionSchema = z.object({
    emoji: z.string(),
    count: z.number().default(0),
    mine: z.boolean().default(false),
});

export const reactionUserSchema = z.object({
    name: z.string().default(''),
    displayName: z.string().nullish().transform(value => value ?? ''),
    mine: z.boolean().default(false),
});

export const reactionDetailSchema = z.object({
    emoji: z.string(),
    count: z.number().default(0),
    mine: z.boolean().default(false),
    users: z.array(reactionUserSchema).default([]),
});

export const reactionDetailsSchema = z.array(reactionDetailSchema);

export const quotedSchema = z.object({
    name: z.string(),
    sender: z.string().nullish().transform(value => value ?? ''),
    text: z.string().nullish().transform(value => value ?? ''),
});

export const messageSchema = z.object({
    name: z.string(),
    sender: senderSchema,
    text: z.string().nullish().transform(value => value ?? ''),
    formattedText: z.string().nullish().transform(value => value ?? ''),
    createTime: z.string().nullish(),
    lastUpdateTime: z.string().nullish(),
    thread: z.string().nullish().transform(value => value ?? ''),
    threadReply: z.boolean().default(false),
    mine: z.boolean().default(false),
    quotedMessage: quotedSchema.nullish(),
    attachments: z.array(attachmentSchema).default([]),
    reactions: z.array(reactionSchema).default([]),
});

export const messagePageSchema = z.object({
    messages: z.array(messageSchema).default([]),
    nextPageToken: z.string().nullish(),
});

export const directResultSchema = z.object({space: z.string()});

export const postBodySchema = z.object({
    text: z.string().min(1).max(32000),
    thread: z.string().max(300).regex(/^spaces\/[A-Za-z0-9_-]{1,128}\/threads\/[A-Za-z0-9_.-]{1,256}$/).optional(),
    quote: z.string().max(400).regex(/^spaces\/[A-Za-z0-9_-]{1,128}\/messages\/[A-Za-z0-9_.-]{1,256}$/).optional(),
});

export const MAX_CHAT_FILES = 10;
export const MAX_CHAT_BYTES = 25 * 1024 * 1024;

export const postWithFilesBodySchema = z.object({
    text: z.string().max(32000).default(''),
    thread: postBodySchema.shape.thread,
    quote: postBodySchema.shape.quote,
});

export const editBodySchema = z.object({
    text: z.string().min(1).max(32000),
});

export const reactionBodySchema = z.object({
    emoji: z.string().min(1).max(64),
});

export const directBodySchema = z.object({
    email: z.string().min(3).max(320),
});

export const teamsBodySchema = z.object({
    spaces: z.array(z.string().max(160)).max(500),
});

export type ChatSpace = z.infer<typeof spaceSchema>;
export type ChatSpacePage = z.infer<typeof spacePageSchema>;
export type ChatTeam = z.infer<typeof teamSchema>;
export type ChatTeams = z.infer<typeof teamsSchema>;
export type TeamsBody = z.infer<typeof teamsBodySchema>;
export type ChatSender = z.infer<typeof senderSchema>;
export type ChatAttachment = z.infer<typeof attachmentSchema>;
export type ChatReaction = z.infer<typeof reactionSchema>;
export type ChatReactionDetail = z.infer<typeof reactionDetailSchema>;
export type ChatMessage = z.infer<typeof messageSchema>;
export type ChatMessagePage = z.infer<typeof messagePageSchema>;
export type ChatSpaceType = typeof SPACE_TYPES[number];
export type PostBody = z.infer<typeof postBodySchema>;
export type EditBody = z.infer<typeof editBodySchema>;
export type ReactionBody = z.infer<typeof reactionBodySchema>;
export type DirectBody = z.infer<typeof directBodySchema>;
