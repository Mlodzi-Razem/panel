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
import { usePathname } from "next/navigation";
import { useTranslations } from "next-intl";
import { ArrowSquareOutIcon, XIcon } from "@phosphor-icons/react/ssr";
import mrLogo from "@/assets/mr-logo.svg";
import { useMailUnread } from "@/components/mailbox/useMailUnread";
import { NAV_ICONS } from "@/components/shell/navIcons";
import { activeHref, NavGroup } from "@/components/shell/nav";
import styles from "./Shell.module.scss";

export default function SideNav({groups, collapsed, drawerOpen, mobile, onClose}: {
    groups: NavGroup[];
    collapsed: boolean;
    drawerOpen: boolean;
    mobile: boolean;
    onClose: () => void;
}) {
    const t = useTranslations('menu');
    const pathname = usePathname();
    const active = activeHref(pathname, groups);
    const mailUnread = useMailUnread(groups.some(group => group.items.some(item => item.live === 'mail')));

    return <nav id="panel-sidebar"
                className={styles.sidebar}
                data-open={drawerOpen}
                data-collapsed={collapsed}
                aria-label={t('navigation')}>
        <div className={styles.drawerHead}>
            <Link href="/" className={styles.brandLink}>
                <Image src={mrLogo} alt="Młodzi Razem" unoptimized className={styles.logo}/>
                <span className={styles.brandLabel}>{t('panel')}</span>
            </Link>
            <button type="button"
                    className={styles.iconButton}
                    aria-label={t('closeMenu')}
                    tabIndex={mobile && !drawerOpen ? -1 : undefined}
                    onClick={onClose}>
                <XIcon aria-hidden/>
            </button>
        </div>
        <div className={styles.groups}>
            {groups.filter(g => g.items.length > 0).map(group => <div key={group.labelKey} className={styles.group}>
                <p className={styles.groupLabel}>{t(group.labelKey)}</p>
                <hr className={styles.groupRule} aria-hidden/>
                <ul>
                    {group.items.map(item => <li key={item.href}>
                        {item.external
                            ? <a href={item.href}
                                 className={styles.item}
                                 target="_blank"
                                 rel="noopener noreferrer"
                                 title={collapsed ? t(item.labelKey) : undefined}>
                                {NAV_ICONS[item.icon]}
                                <span className={styles.itemLabel}>{t(item.labelKey)}</span>
                                <ArrowSquareOutIcon aria-hidden className={styles.itemExternal}/>
                                <span className={styles.srOnly}>{t('opensInNewTab')}</span>
                            </a>
                            : <Link href={item.href}
                              className={styles.item}
                              title={collapsed ? t(item.labelKey) : undefined}
                              aria-current={item.href === active ? 'page' : undefined}>
                            {NAV_ICONS[item.icon]}
                            <span className={styles.itemLabel}>{t(item.labelKey)}</span>
                            {item.badge !== undefined && item.badge > 0 &&
                                <span className={styles.itemBadge} aria-label={t('pendingCount', {count: item.badge})}>
                                    {item.badge}
                                </span>}
                            {item.live === 'mail' && mailUnread > 0 &&
                                <span className={styles.itemBadge} aria-label={t('mailUnread', {count: mailUnread})}>
                                    {mailUnread > 99 ? '99+' : mailUnread}
                                </span>}
                        </Link>}
                    </li>)}
                </ul>
            </div>)}
        </div>
    </nav>;
}
