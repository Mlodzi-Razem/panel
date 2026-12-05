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
import { useLocale, useTranslations } from "next-intl";
import { CaretDownIcon, CaretRightIcon, FileIcon, ImageIcon } from "@phosphor-icons/react/ssr";
import Avatar from "@/components/ui/Avatar";
import { attachmentUrl } from "@/components/mailbox/mailClient";
import { buildSrcDoc, displayName, formatAddress, formatFullDate, formatSize } from "@/components/mailbox/format";
import type { MailMessage } from "@/panel-api/mailbox/types";
import styles from "./Mailbox.module.scss";

export default function MessageCard({message, open, single, onToggle, onShowImages, imagesShown}: {
    message: MailMessage;
    open: boolean;
    single: boolean;
    onToggle: () => void;
    onShowImages: () => void;
    imagesShown: boolean;
}) {
    const t = useTranslations('mailbox.message');
    const locale = useLocale();
    const sender = displayName(message.from) || t('unknownSender');
    const attachments = message.attachments.filter(attachment => !attachment.inline);

    return <article className={styles.message} data-open={open} data-single={single}>
        <button type="button" className={styles.messageHead} aria-expanded={open}
                aria-label={open ? t('collapse') : t('expand')} onClick={onToggle}>
            <Avatar name={sender} size={36}/>
            <span className={styles.messageWho}>
                <strong data-unread={message.unread}>{sender}</strong>
                {open
                    ? <small>
                        {message.from ? formatAddress(message.from) : ''}
                    </small>
                    : <small className={styles.messageSnippet}>{(message.text ?? '').slice(0, 140)}</small>}
            </span>
            <time dateTime={message.date ?? undefined}>{formatFullDate(message.date, locale)}</time>
            {open ? <CaretDownIcon aria-hidden/> : <CaretRightIcon aria-hidden/>}
        </button>
        {open && <div className={styles.messageBody}>
            <dl className={styles.recipients}>
                {message.to.length > 0 && <>
                    <dt>{t('to')}</dt>
                    <dd>{message.to.map(formatAddress).join(', ')}</dd>
                </>}
                {message.cc.length > 0 && <>
                    <dt>{t('cc')}</dt>
                    <dd>{message.cc.map(formatAddress).join(', ')}</dd>
                </>}
            </dl>
            {message.hasRemoteImages && !imagesShown && <div className={styles.imageBar} role="status">
                <ImageIcon aria-hidden/>
                <span>{t('imagesBlocked')}</span>
                <button type="button" onClick={onShowImages}>{t('showImages')}</button>
            </div>}
            {message.html
                ? <iframe className={styles.frame}
                          data-single={single}
                          title={t('bodyFrame')}
                          sandbox="allow-popups allow-popups-to-escape-sandbox"
                          referrerPolicy="no-referrer"
                          srcDoc={buildSrcDoc(message.html)}/>
                : <pre className={styles.plain}>{message.text?.trim() ? message.text : t('emptyBody')}</pre>}
            {attachments.length > 0 && <ul className={styles.attachments} aria-label={t('attachments')}>
                {attachments.map(attachment => <li key={attachment.id}>
                    <a href={attachmentUrl(message.id, attachment.id)}
                       download={attachment.filename || undefined}
                       aria-label={t('download', {name: attachment.filename})}>
                        <FileIcon aria-hidden/>
                        <span>{attachment.filename}</span>
                        <small>{formatSize(attachment.size)}</small>
                    </a>
                </li>)}
            </ul>}
        </div>}
    </article>;
}
