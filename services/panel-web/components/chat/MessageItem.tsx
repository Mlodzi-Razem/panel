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
import { useLocale, useTranslations } from "next-intl";
import {
    ArrowBendUpLeftIcon,
    PaperclipIcon,
    PencilSimpleIcon,
    SmileyIcon,
    TrashIcon,
} from "@phosphor-icons/react/ssr";
import Avatar from "@/components/ui/Avatar";
import { attachmentUrl } from "@/components/chat/chatClient";
import { formatTime, safeHref, segments } from "@/components/chat/format";
import type { ChatMessage } from "@/panel-api/chat/types";
import styles from "./Chat.module.scss";

export const QUICK_EMOJI = ['👍', '❤️', '😂', '🎉', '😮', '🙏'] as const;

function Body({text}: { text: string }) {
    return <p className={styles.text}>
        {segments(text).map((part, index) => {
            const href = part.href ? safeHref(part.href) : null;
            return href
                ? <a key={index} href={href} target="_blank" rel="noopener noreferrer">{part.text}</a>
                : <React.Fragment key={index}>{part.text}</React.Fragment>;
        })}
    </p>;
}

export type MessageHandlers = {
    onReply?: (message: ChatMessage) => void;
    onEdit: (message: ChatMessage, text: string) => Promise<void>;
    onDelete: (message: ChatMessage) => void;
    onReact: (message: ChatMessage, emoji: string) => void;
    onWho: (message: ChatMessage) => Promise<{ emoji: string; names: string[] }[]>;
};

export default function MessageItem({message, handlers}: {
    message: ChatMessage;
    handlers: MessageHandlers;
}) {
    const t = useTranslations('chat');
    const locale = useLocale();
    const [editing, setEditing] = useState<string | null>(null);
    const [picker, setPicker] = useState(false);
    const [saving, setSaving] = useState(false);
    const [who, setWho] = useState<{ key: string; names: Record<string, string> } | null>(null);
    const sender = message.sender.displayName || t('unknownSender');

    const save = () => {
        const text = editing?.trim();
        if (!text || saving) {
            return;
        }
        setSaving(true);
        handlers.onEdit(message, text)
            .then(() => setEditing(null))
            .catch(() => undefined)
            .finally(() => setSaving(false));
    };

    const reactionKey = message.reactions.map(reaction => `${reaction.emoji}:${reaction.count}`).join('|');

    const loadWho = () => {
        if (who?.key === reactionKey) {
            return;
        }
        handlers.onWho(message)
            .then(list => setWho({
                key: reactionKey,
                names: Object.fromEntries(list.map(item => [item.emoji, item.names.join(', ')])),
            }))
            .catch(() => undefined);
    };

    return <div className={styles.message} data-mine={message.mine}>
        <Avatar name={sender} size={36}/>
        <div className={styles.messageMain}>
            <div className={styles.messageHead}>
                <strong>{sender}</strong>
                <time dateTime={message.createTime ?? undefined}>{formatTime(message.createTime, locale)}</time>
                {message.lastUpdateTime && <small>{t('edited')}</small>}
            </div>
            {message.quotedMessage && <blockquote className={styles.quote}>
                <strong>{message.quotedMessage.sender}</strong>
                <span>{message.quotedMessage.text}</span>
            </blockquote>}
            {editing !== null
                ? <div className={styles.editor}>
                    <textarea value={editing} rows={2} autoFocus aria-label={t('edit')}
                              onChange={event => setEditing(event.target.value)}
                              onKeyDown={event => {
                                  if (event.key === 'Escape') {
                                      setEditing(null);
                                  } else if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
                                      event.preventDefault();
                                      save();
                                  }
                              }}/>
                    <span>
                        <button type="button" className={styles.smallPrimary} disabled={saving || !editing.trim()}
                                onClick={save}>{t('save')}</button>
                        <button type="button" className={styles.smallButton}
                                onClick={() => setEditing(null)}>{t('cancel')}</button>
                    </span>
                </div>
                : message.text && <Body text={message.text}/>}
            {message.attachments.length > 0 && <ul className={styles.attachments}>
                {message.attachments.map(attachment => <li key={attachment.name}>
                    {attachment.contentType.startsWith('image/')
                        ? <a className={styles.imageLink} href={attachmentUrl(attachment.name)} target="_blank"
                             rel="noopener noreferrer">
                            {/* eslint-disable-next-line @next/next/no-img-element */}
                            <img src={attachmentUrl(attachment.name)} alt={attachment.contentName || t('attachment')}
                                 loading="lazy" decoding="async"/>
                        </a>
                        : <a href={attachmentUrl(attachment.name)} download>
                            <PaperclipIcon aria-hidden/>
                            {attachment.contentName || t('attachment')}
                        </a>}
                </li>)}
            </ul>}
            {message.reactions.length > 0 && <ul className={styles.reactions}>
                {message.reactions.map(reaction => <li key={reaction.emoji}>
                    <button type="button" aria-label={t('react', {emoji: reaction.emoji})}
                            aria-pressed={reaction.mine} data-mine={reaction.mine}
                            title={who?.key === reactionKey ? who.names[reaction.emoji] : undefined}
                            onMouseEnter={loadWho} onFocus={loadWho}
                            onClick={() => handlers.onReact(message, reaction.emoji)}>
                        <span aria-hidden>{reaction.emoji}</span> {reaction.count}
                    </button>
                </li>)}
            </ul>}
            {picker && <ul className={styles.picker} aria-label={t('reactionPicker')}>
                {QUICK_EMOJI.map(emoji => <li key={emoji}>
                    <button type="button" aria-label={t('react', {emoji})} onClick={() => {
                        setPicker(false);
                        handlers.onReact(message, emoji);
                    }}>{emoji}</button>
                </li>)}
            </ul>}
        </div>
        <div className={styles.tools} role="toolbar" aria-label={t('actions')}>
            <button type="button" aria-label={t('addReaction')} onClick={() => setPicker(value => !value)}>
                <SmileyIcon aria-hidden/>
            </button>
            {handlers.onReply && <button type="button" aria-label={t('reply')} onClick={() => handlers.onReply?.(message)}>
                <ArrowBendUpLeftIcon aria-hidden/>
            </button>}
            {message.mine && <button type="button" aria-label={t('edit')} onClick={() => setEditing(message.text)}>
                <PencilSimpleIcon aria-hidden/>
            </button>}
            {message.mine && <button type="button" aria-label={t('delete')} onClick={() => handlers.onDelete(message)}>
                <TrashIcon aria-hidden/>
            </button>}
        </div>
    </div>;
}
