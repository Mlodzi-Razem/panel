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
import { useTranslations } from "next-intl";
import {
    EnvelopeSimpleIcon,
    FileTextIcon,
    PencilSimpleLineIcon,
    PaperPlaneTiltIcon,
    StarIcon,
    TagIcon,
    UsersThreeIcon,
    TrashIcon,
    WarningOctagonIcon,
    WarningIcon,
} from "@phosphor-icons/react/ssr";
import { isSystemFolder, SHARED_PREFIX, SystemFolder } from "@/components/mailbox/format";
import type { MailLabel, SharedMailbox } from "@/panel-api/mailbox/types";
import styles from "./Mailbox.module.scss";

const ICONS: Record<SystemFolder, React.ReactNode> = {
    INBOX: <EnvelopeSimpleIcon aria-hidden/>,
    SENT: <PaperPlaneTiltIcon aria-hidden/>,
    DRAFT: <FileTextIcon aria-hidden/>,
    STARRED: <StarIcon aria-hidden/>,
    IMPORTANT: <WarningIcon aria-hidden/>,
    SPAM: <WarningOctagonIcon aria-hidden/>,
    TRASH: <TrashIcon aria-hidden/>,
};

export default function FolderList({system, user, shared, selected, onSelect, onCompose}: {
    system: MailLabel[];
    user: MailLabel[];
    shared: SharedMailbox[];
    selected: string;
    onSelect: (id: string) => void;
    onCompose: () => void;
}) {
    const t = useTranslations('mailbox');

    const item = (label: MailLabel) => {
        const builtin = isSystemFolder(label.id);
        const count = label.id === 'DRAFT' ? 0 : label.unread;
        return <li key={label.id}>
            <button type="button" className={styles.folder}
                    aria-current={label.id === selected ? 'page' : undefined}
                    onClick={() => onSelect(label.id)}>
                {builtin ? ICONS[label.id as SystemFolder] : <TagIcon aria-hidden/>}
                <span>{builtin ? t(`folders.${label.id as SystemFolder}`) : label.name}</span>
                {count > 0 && <b aria-label={t('unreadCount', {count})}>{count}</b>}
            </button>
        </li>;
    };

    return <nav className={styles.folders} aria-label={t('foldersLabel')}>
        <button type="button" className={styles.compose} onClick={onCompose}>
            <PencilSimpleLineIcon aria-hidden/> {t('newMessage')}
        </button>
        <ul>{system.map(item)}</ul>
        {shared.length > 0 && <>
            <p className={styles.foldersHeading}>{t('sharedHeading')}</p>
            <ul>{shared.map(box => {
                const id = `${SHARED_PREFIX}${box.address}`;
                return <li key={id}>
                    <button type="button" className={styles.folder} title={box.address}
                            aria-current={id === selected ? 'page' : undefined}
                            onClick={() => onSelect(id)}>
                        <UsersThreeIcon aria-hidden/>
                        <span>{box.name}</span>
                    </button>
                </li>;
            })}</ul>
        </>}
        {user.length > 0 && <>
            <p className={styles.foldersHeading}>{t('labelsHeading')}</p>
            <ul>{user.map(item)}</ul>
        </>}
    </nav>;
}
