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

import React, { useState } from "react";
import { useTranslations } from "next-intl";
import {
    ArchiveIcon,
    ArrowBendDoubleUpLeftIcon,
    ArrowBendUpLeftIcon,
    ArrowBendUpRightIcon,
    ArrowUUpLeftIcon,
    CaretLeftIcon,
    EnvelopeSimpleIcon,
    PencilSimpleIcon,
    StarIcon,
    TrashIcon,
} from "@phosphor-icons/react/ssr";
import MessageCard from "@/components/mailbox/MessageCard";
import type { ComposeMode } from "@/components/mailbox/compose";
import type { MailThread } from "@/panel-api/mailbox/types";
import styles from "./Mailbox.module.scss";

export type ThreadAction = 'archive' | 'trash' | 'restore' | 'markUnread' | 'star';

export default function ReadingPane({thread, inTrash, imagesShown, onBack, onAction, onCompose, onEditDraft, onShowImages}: {
    thread: MailThread;
    inTrash: boolean;
    imagesShown: boolean;
    onBack: () => void;
    onAction: (action: ThreadAction) => void;
    onCompose: (mode: ComposeMode) => void;
    onEditDraft: () => void;
    onShowImages: () => void;
}) {
    const t = useTranslations('mailbox');
    const [overrides, setOverrides] = useState<Record<string, boolean>>({});
    const starred = thread.labelIds.includes('STARRED');
    const lastId = thread.messages[thread.messages.length - 1]?.id;
    const single = thread.messages.length === 1;

    const button = (label: string, icon: React.ReactNode, action: () => void, pressed?: boolean) =>
        <button type="button" className={styles.action} aria-pressed={pressed} onClick={action}>
            {icon}<span>{label}</span>
        </button>;

    return <div className={styles.reading}>
        <div className={styles.readingTop}>
            <button type="button" className={styles.backButton} onClick={onBack} aria-label={t('back')}>
                <CaretLeftIcon aria-hidden/>
            </button>
            <h2 className={styles.subject}>{thread.subject || t('noSubject')}</h2>
        </div>
        <div className={styles.actionBar} role="toolbar" aria-label={t('actions.label')}>
            {thread.labelIds.includes('DRAFT')
                && button(t('actions.editDraft'), <PencilSimpleIcon aria-hidden/>, onEditDraft)}
            {button(t('actions.reply'), <ArrowBendUpLeftIcon aria-hidden/>, () => onCompose('reply'))}
            {button(t('actions.replyAll'), <ArrowBendDoubleUpLeftIcon aria-hidden/>, () => onCompose('replyAll'))}
            {button(t('actions.forward'), <ArrowBendUpRightIcon aria-hidden/>, () => onCompose('forward'))}
            {inTrash
                ? button(t('actions.restore'), <ArrowUUpLeftIcon aria-hidden/>, () => onAction('restore'))
                : <>
                    {button(t('actions.archive'), <ArchiveIcon aria-hidden/>, () => onAction('archive'))}
                    {button(t('actions.delete'), <TrashIcon aria-hidden/>, () => onAction('trash'))}
                </>}
            {button(t('actions.markUnread'), <EnvelopeSimpleIcon aria-hidden/>, () => onAction('markUnread'))}
            {button(starred ? t('unstar') : t('star'), <StarIcon aria-hidden weight={starred ? 'fill' : 'regular'}/>,
                () => onAction('star'), starred)}
        </div>
        <div className={styles.messages} data-single={single}>
            {thread.messages.map(message => <MessageCard key={message.id}
                                                         message={message}
                                                         single={single}
                                                         open={overrides[message.id] ?? message.id === lastId}
                                                         imagesShown={imagesShown}
                                                         onShowImages={onShowImages}
                                                         onToggle={() => setOverrides({
                                                             ...overrides,
                                                             [message.id]: !(overrides[message.id] ?? message.id === lastId),
                                                         })}/>)}
        </div>
    </div>;
}
