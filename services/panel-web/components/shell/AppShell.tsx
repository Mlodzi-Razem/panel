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
import { usePathname } from "next/navigation";
import { useTranslations } from "next-intl";
import AccountMenu from "@/components/shell/AccountMenu";
import BottomNav from "@/components/shell/BottomNav";
import SideNav from "@/components/shell/SideNav";
import Topbar from "@/components/shell/Topbar";
import { NavGroup } from "@/components/shell/nav";
import { useIsMobile, useSidebarCollapsed } from "@/components/shell/useShellState";
import styles from "./Shell.module.scss";

export type SidebarUser = { name: string; email?: string | null; image?: string | null };

/**
 * Application frame from the mock-ups: white top bar, light side menu (collapsible to 68 px icons on desktop,
 * a drawer below 768 px) and a bottom navigation on phones. The skip link is the first focusable element (C9).
 */
export default function AppShell({user, groups, children}: React.PropsWithChildren<{
    user: SidebarUser;
    groups: NavGroup[];
}>) {
    const t = useTranslations('menu');
    const pathname = usePathname();
    const mobile = useIsMobile();
    const [collapsed, setCollapsed] = useSidebarCollapsed();
    // the drawer closes itself on navigation: it is "open" only for the path it was opened on
    const [drawerPath, setDrawerPath] = useState<string | null>(null);
    const drawerOpen = mobile && drawerPath === pathname;
    const expanded = mobile ? drawerOpen : !collapsed;

    useEffect(() => {
        if (!drawerOpen) {
            return;
        }
        const onKey = (event: KeyboardEvent) => {
            if (event.key === 'Escape') {
                setDrawerPath(null);
            }
        };
        window.addEventListener('keydown', onKey);
        return () => window.removeEventListener('keydown', onKey);
    }, [drawerOpen]);

    const toggle = () => {
        if (mobile) {
            setDrawerPath(drawerOpen ? null : pathname);
        } else {
            setCollapsed(!collapsed);
        }
    };

    return <div className={styles.shell} data-collapsed={!mobile && collapsed}>
        <a className={styles.skipLink} href="#main-content">{t('skipToContent')}</a>
        <Topbar groups={groups}
                menuExpanded={expanded}
                onToggleMenu={toggle}
                account={<AccountMenu user={user}/>}/>
        <div className={styles.body}>
            <div className={styles.backdrop} data-open={drawerOpen} onClick={() => setDrawerPath(null)} aria-hidden/>
            <SideNav groups={groups}
                     collapsed={!mobile && collapsed}
                     drawerOpen={drawerOpen}
                     mobile={mobile}
                     onClose={() => setDrawerPath(null)}/>
            <div className={styles.main} id="main-content">
                {children}
            </div>
        </div>
        <BottomNav groups={groups}/>
    </div>;
}
