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

export const CHANNELS = ['PANEL', 'CHAT', 'EMAIL'] as const;
export const MODES = ['OFF', 'INSTANT', 'DIGEST'] as const;

export const notificationSchema = z.object({
    id: z.number(),
    category: z.string(),
    categoryLabel: z.string(),
    kind: z.string(),
    title: z.string(),
    link: z.string(),
    createdAt: z.string(),
    read: z.boolean(),
});

export const notificationPageSchema = z.object({
    items: z.array(notificationSchema),
    page: z.number(),
    size: z.number(),
    totalItems: z.number(),
    totalPages: z.number(),
    unreadCount: z.number(),
});

export const preferencesSchema = z.object({
    categories: z.array(z.object({
        category: z.string(),
        label: z.string(),
        mandatory: z.boolean(),
        modes: z.record(z.string(), z.enum(MODES)),
    })),
    channels: z.record(z.string(), z.boolean()),
});

export type AppNotification = z.infer<typeof notificationSchema>;
export type NotificationPageData = z.infer<typeof notificationPageSchema>;
export type NotificationPreferences = z.infer<typeof preferencesSchema>;
export type PreferenceChange = { category: string; channel: typeof CHANNELS[number]; mode: typeof MODES[number] };

export const listNotifications = (page: number, size: number, unread: boolean, category?: string) =>
    apiCall({method: 'GET', path: '/notifications', query: {page, size, unread: unread ? 'true' : 'false', category}},
        notificationPageSchema);

export const getUnreadCount = () =>
    apiCall({method: 'GET', path: '/notifications/unread-count'}, z.object({unread: z.number()}));

export const markNotificationRead = (id: number) =>
    apiCall({method: 'POST', path: `/notifications/${id}/read`}, z.unknown());

export const markAllNotificationsRead = () =>
    apiCall({method: 'POST', path: '/notifications/read-all'}, z.object({marked: z.number()}));

export const getNotificationPreferences = () =>
    apiCall({method: 'GET', path: '/notifications/preferences'}, preferencesSchema);

export const saveNotificationPreferences = (changes: PreferenceChange[]) =>
    apiCall({method: 'PUT', path: '/notifications/preferences', body: {changes}}, preferencesSchema);
