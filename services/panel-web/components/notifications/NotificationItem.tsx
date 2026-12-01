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

"use client";

import React from "react";
import Link from "next/link";
import { markReadAction } from "@/app/actions/notifications";
import type { AppNotification } from "@/panel-api/notifications/notifications";
import styles from "./Notifications.module.scss";

const formatter = new Intl.DateTimeFormat('pl-PL', {dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Warsaw'});

/** A notification is a title and a link; opening it marks it read (the target page checks permissions itself). */
export default function NotificationItem({notification}: { notification: AppNotification }) {
    const open = () => {
        if (!notification.read) {
            void markReadAction(notification.id);
        }
    };

    return <li>
        <Link href={notification.link} className={styles.item} data-unread={!notification.read} onClick={open}>
            <span>{notification.title}</span>
            <span className={styles.meta}>
                {notification.categoryLabel} · <time dateTime={notification.createdAt}>
                {formatter.format(new Date(notification.createdAt))}</time>
            </span>
        </Link>
    </li>;
}
