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
import Image from "next/image";
import { useRouter } from "next/navigation";
import { useTranslations } from "next-intl";
import { BellIcon, ListIcon, MagnifyingGlassIcon } from "@phosphor-icons/react/ssr";
import mrLogo from "@/assets/mr-logo.svg";
import { NavGroup } from "@/components/shell/nav";
import styles from "./Shell.module.scss";

export default function Topbar({groups, menuExpanded, onToggleMenu, account}: {
    groups: NavGroup[];
    menuExpanded: boolean;
    onToggleMenu: () => void;
    account: React.ReactNode;
}) {
    const t = useTranslations('menu');
    const router = useRouter();
    const items = groups.flatMap(g => g.items);
    const canSearchMembers = items.some(item => item.href === '/members');
    const pending = items.reduce((sum, item) => sum + (item.badge ?? 0), 0);
    const bellTarget = items.find(item => item.badge !== undefined && item.badge > 0)?.href ?? '/#start-affairs';

    const submit = (event: React.FormEvent<HTMLFormElement>) => {
        event.preventDefault();
        const q = String(new FormData(event.currentTarget).get('q') ?? '').trim();
        // TODO: one search over people, threads and files; for now the existing member search is the only target
        if (canSearchMembers && q) {
            router.push(`/members?q=${encodeURIComponent(q.slice(0, 100))}`);
        }
    };

    return <header className={styles.topbar}>
        <button type="button"
                className={styles.menuButton}
                aria-label={t('toggleMenu')}
                aria-expanded={menuExpanded}
                aria-controls="panel-sidebar"
                onClick={onToggleMenu}>
            <ListIcon aria-hidden/>
        </button>
        <Link href="/" className={styles.topbarBrand}>
            <Image src={mrLogo} alt="Młodzi Razem" unoptimized className={styles.topbarLogo} loading="eager"/>
            <span className={styles.topbarSeparator} aria-hidden/>
            <span className={styles.topbarTitle}>{t('panel')}</span>
        </Link>
        <form className={styles.search} role="search" onSubmit={submit}>
            <MagnifyingGlassIcon aria-hidden/>
            <label htmlFor="panel-search" className={styles.srOnly}>{t('search')}</label>
            <input id="panel-search"
                   name="q"
                   type="search"
                   maxLength={100}
                   autoComplete="off"
                   placeholder={canSearchMembers ? t('searchPlaceholder') : t('searchPlaceholderNone')}/>
        </form>
        <div className={styles.topbarActions}>
            <Link href={bellTarget}
                  className={styles.circleButton}
                  aria-label={pending > 0 ? t('notificationsCount', {count: pending}) : t('notifications')}>
                <BellIcon aria-hidden/>
                {pending > 0 && <span className={styles.bellDot} aria-hidden/>}
            </Link>
            {account}
        </div>
    </header>;
}
