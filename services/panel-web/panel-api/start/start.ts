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
import { apiCall } from "@/panel-api/members/client";

export const quickLinkSchema = z.object({key: z.string(), url: z.string()});
export const linksSchema = z.object({links: z.array(quickLinkSchema)});

export const announcementSchema = z.object({
    id: z.number(),
    bodyId: z.number(),
    bodyName: z.string(),
    title: z.string(),
    content: z.string().nullish(),
    linkUrl: z.string().nullish(),
    urgentUntil: z.string().nullish(),
    authorLabel: z.string(),
    publishedAt: z.string(),
    urgent: z.boolean(),
});

export const announcementsSchema = z.object({
    urgent: announcementSchema.nullish(),
    items: z.array(announcementSchema),
    publishableBodies: z.array(z.object({id: z.number(), name: z.string(), kind: z.string()})),
});

export const chatModeSchema = z.enum(['DISABLED', 'DEMO', 'GOOGLE']);

export const calendarEventSchema = z.object({
    id: z.string(),
    title: z.string(),
    start: z.string().nullish(),
    end: z.string().nullish(),
    startDate: z.string().nullish(),
    endDate: z.string().nullish(),
    location: z.string().nullish(),
    url: z.string().nullish(),
});

export const eventsSchema = z.object({
    mode: chatModeSchema,
    errorCode: z.string().nullish(),
    events: z.array(calendarEventSchema),
});

export type QuickLink = z.infer<typeof quickLinkSchema>;
export type Announcement = z.infer<typeof announcementSchema>;
export type Announcements = z.infer<typeof announcementsSchema>;
export type CalendarEvent = z.infer<typeof calendarEventSchema>;
export type CalendarEvents = z.infer<typeof eventsSchema>;

export const getQuickLinks = () => apiCall({method: 'GET', path: '/start/links'}, linksSchema);

export const getAnnouncements = (limit = 10) =>
    apiCall({method: 'GET', path: '/start/announcements', query: {limit}}, announcementsSchema);

export const getEvents = (limit = 4) =>
    apiCall({method: 'GET', path: '/start/events', query: {limit}}, eventsSchema);

export type PublishInput = {
    bodyId: number;
    title: string;
    content?: string;
    linkUrl?: string;
    urgentUntil?: string;
};

export const publishAnnouncement = (input: PublishInput) =>
    apiCall({method: 'POST', path: '/start/announcements', body: input}, announcementSchema);

export const withdrawAnnouncement = (id: number) =>
    apiCall({method: 'POST', path: `/start/announcements/${id}/withdraw`}, z.unknown());
