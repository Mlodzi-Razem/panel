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

import React, { useEffect, useState } from "react";
import Link from "next/link";
import { useTranslations } from "next-intl";
import { BellIcon } from "@phosphor-icons/react/ssr";
import { unreadCountAction } from "@/app/actions/notifications";
import styles from "./Shell.module.scss";

const POLL_MS = 60_000;

/** The bell: the number of unread notifications, refreshed every 60 s while the tab is visible. */
export default function NotificationBell({pending}: { pending: number }) {
    const t = useTranslations('menu');
    const [unread, setUnread] = useState(0);

    useEffect(() => {
        let alive = true;
        const refresh = async () => {
            if (document.visibilityState !== 'visible') {
                return;
            }
            const count = await unreadCountAction();
            if (alive && count !== null) {
                setUnread(count);
            }
        };
        void refresh();
        const timer = setInterval(() => void refresh(), POLL_MS);
        document.addEventListener('visibilitychange', refresh);
        return () => {
            alive = false;
            clearInterval(timer);
            document.removeEventListener('visibilitychange', refresh);
        };
    }, []);

    const total = unread + pending;
    return <Link href="/powiadomienia"
                 className={styles.circleButton}
                 aria-label={total > 0 ? t('notificationsCount', {count: total}) : t('notifications')}>
        <BellIcon aria-hidden/>
        {total > 0 && <span className={styles.bellCount} aria-hidden>{total > 99 ? '99+' : total}</span>}
    </Link>;
}
