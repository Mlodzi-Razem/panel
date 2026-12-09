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

const addressObject = z.object({
    name: z.string().nullish(),
    email: z.string(),
});

export const addressSchema = z.union([
    addressObject,
    z.string().transform(email => ({name: null as string | null | undefined, email})),
]).transform(value => ({name: value.name ?? null, email: value.email}));

export const labelSchema = z.object({
    id: z.string(),
    name: z.string(),
    type: z.string().default('USER'),
    unread: z.number().default(0),
    total: z.number().default(0),
});

export const threadSummarySchema = z.object({
    id: z.string(),
    subject: z.string().nullish().transform(value => value ?? ''),
    snippet: z.string().nullish().transform(value => value ?? ''),
    from: addressSchema.nullish(),
    participants: z.number().default(1),
    date: z.string().nullish(),
    unread: z.boolean().default(false),
    starred: z.boolean().default(false),
    hasAttachments: z.boolean().default(false),
    labelIds: z.array(z.string()).default([]),
    messageCount: z.number().default(1),
});

export const threadPageSchema = z.object({
    threads: z.array(threadSummarySchema).default([]),
    nextPageToken: z.string().nullish(),
});

export const attachmentSchema = z.object({
    id: z.string(),
    filename: z.string().nullish().transform(value => value ?? ''),
    mimeType: z.string().nullish().transform(value => value ?? 'application/octet-stream'),
    size: z.number().default(0),
    inline: z.boolean().default(false),
    contentId: z.string().nullish(),
});

export const messageSchema = z.object({
    id: z.string(),
    from: addressSchema.nullish(),
    to: z.array(addressSchema).default([]),
    cc: z.array(addressSchema).default([]),
    date: z.string().nullish(),
    unread: z.boolean().default(false),
    starred: z.boolean().default(false),
    html: z.string().nullish(),
    text: z.string().nullish(),
    hasRemoteImages: z.boolean().default(false),
    attachments: z.array(attachmentSchema).default([]),
    headers: z.object({
        messageId: z.string().nullish(),
        references: z.string().nullish(),
        inReplyTo: z.string().nullish(),
    }).nullish().transform(value => value ?? {}),
});

export const threadSchema = z.object({
    id: z.string(),
    subject: z.string().nullish().transform(value => value ?? ''),
    labelIds: z.array(z.string()).default([]),
    messages: z.array(messageSchema).default([]),
});

export const unreadSchema = z.object({inbox: z.number().default(0)});

export const sendResultSchema = z.object({
    id: z.string(),
    threadId: z.string().nullish(),
});

export const draftResultSchema = z.object({
    id: z.string(),
    messageId: z.string().nullish(),
    threadId: z.string().nullish(),
    attachments: z.array(attachmentSchema).default([]),
    bcc: z.array(z.string()).default([]),
});

export const contactSchema = z.object({
    name: z.string().nullish().transform(value => value ?? null),
    email: z.string(),
});

export const contactsSchema = z.union([
    z.array(contactSchema),
    z.object({contacts: z.array(contactSchema)}).transform(value => value.contacts),
]);

export const sharedMailboxSchema = z.object({
    bodyId: z.number(),
    name: z.string(),
    address: z.string(),
});

export const senderSchema = z.object({
    email: z.string(),
    name: z.string().nullish().transform(value => value ?? ''),
    primary: z.boolean().default(false),
});

export const GRANT_STATUSES = ['MISSING', 'CONNECTED', 'REAUTH_REQUIRED', 'REVOKED'] as const;

export const grantSchema = z.object({
    status: z.enum(GRANT_STATUSES),
    scopes: z.array(z.string()).default([]),
    grantedAt: z.string().nullish(),
});

export const composeBodySchema = z.object({
    to: z.array(z.string().min(3).max(320)).max(200).default([]),
    cc: z.array(z.string().min(3).max(320)).max(200).default([]),
    bcc: z.array(z.string().min(3).max(320)).max(200).default([]),
    subject: z.string().max(998).default(''),
    html: z.string().max(5_000_000).default(''),
    text: z.string().max(5_000_000).default(''),
    threadId: z.string().max(128).optional(),
    inReplyTo: z.string().max(998).optional(),
    references: z.string().max(8000).optional(),
    draftId: z.string().max(128).optional(),
    from: z.string().min(3).max(320).optional(),
    keep: z.array(z.object({
        messageId: z.string().regex(/^[A-Za-z0-9_-]{1,128}$/),
        attachmentId: z.string().regex(/^[A-Za-z0-9_.:-]{1,2048}$/),
    })).max(25).optional(),
});

export const modifyBodySchema = z.object({
    addLabelIds: z.array(z.string().regex(/^[A-Za-z0-9_\-.]{1,128}$/)).max(20).default([]),
    removeLabelIds: z.array(z.string().regex(/^[A-Za-z0-9_\-.]{1,128}$/)).max(20).default([]),
});

export type MailAddress = z.infer<typeof addressSchema>;
export type MailLabel = z.infer<typeof labelSchema>;
export type ThreadSummary = z.infer<typeof threadSummarySchema>;
export type ThreadPage = z.infer<typeof threadPageSchema>;
export type MailAttachment = z.infer<typeof attachmentSchema>;
export type MailMessage = z.infer<typeof messageSchema>;
export type MailThread = z.infer<typeof threadSchema>;
export type MailContact = z.infer<typeof contactSchema>;
export type SharedMailbox = z.infer<typeof sharedMailboxSchema>;
export type MailSender = z.infer<typeof senderSchema>;
export type SendResult = z.infer<typeof sendResultSchema>;
export type DraftResult = z.infer<typeof draftResultSchema>;
export type GrantInfo = z.infer<typeof grantSchema>;
export type GrantStatus = typeof GRANT_STATUSES[number];
export type ComposeBody = z.infer<typeof composeBodySchema>;
export type ModifyBody = z.infer<typeof modifyBodySchema>;
