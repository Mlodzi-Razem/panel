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

import React, { useEffect, useRef, useState } from "react";
import Link from "next/link";
import { signOut } from "next-auth/react";
import { useTranslations } from "next-intl";
import { IdentificationCardIcon, SignOutIcon } from "@phosphor-icons/react/ssr";
import Avatar from "@/components/ui/Avatar";
import type { SidebarUser } from "@/components/shell/AppShell";
import styles from "./Shell.module.scss";

export default function AccountMenu({user}: { user: SidebarUser }) {
    const t = useTranslations('menu');
    const [open, setOpen] = useState(false);
    const root = useRef<HTMLDivElement>(null);
    const button = useRef<HTMLButtonElement>(null);

    useEffect(() => {
        if (!open) {
            return;
        }
        const onKey = (event: KeyboardEvent) => {
            if (event.key === 'Escape') {
                setOpen(false);
                button.current?.focus();
            }
        };
        const onPointer = (event: PointerEvent) => {
            if (root.current && !root.current.contains(event.target as Node)) {
                setOpen(false);
            }
        };
        window.addEventListener('keydown', onKey);
        window.addEventListener('pointerdown', onPointer);
        return () => {
            window.removeEventListener('keydown', onKey);
            window.removeEventListener('pointerdown', onPointer);
        };
    }, [open]);

    return <div className={styles.account} ref={root}>
        <button type="button"
                ref={button}
                className={styles.circleButton}
                aria-label={t('accountMenu', {name: user.name})}
                aria-expanded={open}
                aria-controls="panel-account-menu"
                onClick={() => setOpen(!open)}>
            <Avatar name={user.name} image={user.image} size={36}/>
        </button>
        {open && <div id="panel-account-menu" className={styles.accountPopover}>
            <div className={styles.accountWho}>
                <strong>{user.name}</strong>
                {user.email && <span>{user.email}</span>}
            </div>
            <Link href="/user" className={styles.accountItem} onClick={() => setOpen(false)}>
                <IdentificationCardIcon aria-hidden/>{t('user')}
            </Link>
            <button type="button" className={styles.accountItem} onClick={() => signOut()}>
                <SignOutIcon aria-hidden/>{t('logout')}
            </button>
        </div>}
    </div>;
}
