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
import { usePathname } from "next/navigation";
import { useTranslations } from "next-intl";
import { NAV_ICONS } from "@/components/shell/navIcons";
import { activeHref, NavGroup, NavItem } from "@/components/shell/nav";
import styles from "./Shell.module.scss";

/** Phone navigation: the same links (and so the same permissions) as the side menu, only the main ones. */
const BOTTOM_HREFS = ['/', '/kawiarnia', '/panel', '/finanse/kokpit', '/user'];
const BOTTOM_LABELS: Record<string, string> = {'/finanse/kokpit': 'bottomFinance', '/user': 'bottomAccount'};

export default function BottomNav({groups}: { groups: NavGroup[] }) {
    const t = useTranslations('menu');
    const pathname = usePathname();
    const active = activeHref(pathname, groups);
    const all = groups.flatMap(g => g.items);
    const items = BOTTOM_HREFS
        .map(href => all.find(item => item.href === href))
        .filter((item): item is NavItem => item !== undefined);

    if (items.length === 0) {
        return null;
    }

    return <nav className={styles.bottomNav} aria-label={t('bottomNavigation')}>
        <ul>
            {items.map(item => <li key={item.href}>
                <Link href={item.href} aria-current={item.href === active ? 'page' : undefined}>
                    {NAV_ICONS[item.icon]}
                    <span>{t(BOTTOM_LABELS[item.href] ?? item.labelKey)}</span>
                </Link>
            </li>)}
        </ul>
    </nav>;
}
