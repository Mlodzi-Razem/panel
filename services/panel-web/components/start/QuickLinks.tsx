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

import React from "react";
import Link from "next/link";
import { useTranslations } from "next-intl";
import {
    ArrowSquareOutIcon,
    BookOpenTextIcon,
    CalendarBlankIcon,
    ChatCircleDotsIcon,
    CoffeeIcon,
    EnvelopeSimpleIcon,
    FolderOpenIcon,
    LifebuoyIcon,
    SquaresFourIcon,
} from "@phosphor-icons/react/ssr";
import { QuickLink } from "@/panel-api/start/start";
import styles from "./Start.module.scss";

type Entry = { key: string; icon: React.ReactNode; href?: string };

/** Fixed order; addresses of the Google links come from the server configuration, a missing one hides the link. */
const ENTRIES: Entry[] = [
    {key: 'mail', icon: <EnvelopeSimpleIcon aria-hidden/>},
    {key: 'chat', icon: <ChatCircleDotsIcon aria-hidden/>},
    {key: 'kawiarnia', icon: <CoffeeIcon aria-hidden/>, href: '/kawiarnia'},
    {key: 'calendar', icon: <CalendarBlankIcon aria-hidden/>},
    {key: 'drive', icon: <FolderOpenIcon aria-hidden/>},
    {key: 'wiki', icon: <BookOpenTextIcon aria-hidden/>},
    {key: 'panel', icon: <SquaresFourIcon aria-hidden/>, href: '/panel'},
    {key: 'help', icon: <LifebuoyIcon aria-hidden/>},
];

export default function QuickLinks({links}: { links: QuickLink[] }) {
    const t = useTranslations('start');
    const urls = new Map(links.map(l => [l.key, l.url]));
    const visible = ENTRIES.filter(e => e.href || urls.has(e.key));

    return <nav className={styles.quickLinks} aria-label={t('linksTitle')}>
        <ul className={styles.links}>
            {visible.map(entry => <li key={entry.key}>
                {entry.href
                    ? <Link href={entry.href} className={styles.linkTile}>
                        <span className={styles.linkIcon}>{entry.icon}</span><span>{t(`link.${entry.key}`)}</span>
                    </Link>
                    : <a href={urls.get(entry.key)} className={styles.linkTile} target="_blank" rel="noopener noreferrer">
                        <span className={styles.linkIcon}>{entry.icon}</span>
                        <span>{t(`link.${entry.key}`)}</span>
                        <ArrowSquareOutIcon aria-hidden className={styles.external}/>
                        <span className={styles.srOnly}>{t('opensInNewTab')}</span>
                    </a>}
            </li>)}
        </ul>
    </nav>;
}
