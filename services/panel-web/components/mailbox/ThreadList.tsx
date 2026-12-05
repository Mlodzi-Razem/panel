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

import React, { useEffect, useRef } from "react";
import { useLocale, useTranslations } from "next-intl";
import { PaperclipIcon, StarIcon } from "@phosphor-icons/react/ssr";
import Avatar from "@/components/ui/Avatar";
import { displayName, formatListDate } from "@/components/mailbox/format";
import type { ThreadSummary } from "@/panel-api/mailbox/types";
import styles from "./Mailbox.module.scss";

export default function ThreadList({threads, selectedId, hasMore, loadingMore, onLoadMore, onSelect, onStar}: {
    threads: ThreadSummary[];
    selectedId: string | null;
    hasMore: boolean;
    loadingMore: boolean;
    onLoadMore: () => void;
    onSelect: (id: string) => void;
    onStar: (thread: ThreadSummary) => void;
}) {
    const t = useTranslations('mailbox');
    const locale = useLocale();
    const root = useRef<HTMLUListElement | null>(null);
    const sentinel = useRef<HTMLLIElement | null>(null);

    useEffect(() => {
        const target = sentinel.current;
        if (!target || !hasMore || loadingMore) {
            return;
        }
        const observer = new IntersectionObserver(entries => {
            if (entries.some(entry => entry.isIntersecting)) {
                onLoadMore();
            }
        }, {root: root.current, rootMargin: '200px'});
        observer.observe(target);
        return () => observer.disconnect();
    }, [hasMore, loadingMore, onLoadMore, threads.length]);

    return <ul ref={root} className={styles.threads} aria-label={t('listLabel')}>
        {threads.map(thread => {
            const sender = displayName(thread.from) || t('unknownSender');
            return <li key={thread.id} className={styles.thread}
                       data-selected={thread.id === selectedId}
                       data-unread={thread.unread}>
                <button type="button" className={styles.threadMain}
                        aria-current={thread.id === selectedId ? 'true' : undefined}
                        onClick={() => onSelect(thread.id)}>
                    <Avatar name={sender} size={36}/>
                    <span className={styles.threadText}>
                        <span className={styles.threadLine}>
                            <span className={styles.threadSender}>
                                {sender}{thread.messageCount > 1 && <small> {thread.messageCount}</small>}
                            </span>
                            <time className={styles.threadDate} dateTime={thread.date ?? undefined}>
                                {formatListDate(thread.date, locale)}
                            </time>
                        </span>
                        <span className={styles.threadSubject}>{thread.subject || t('noSubject')}</span>
                        <span className={styles.threadSnippet}>{thread.snippet}</span>
                    </span>
                </button>
                <span className={styles.threadMeta}>
                    {thread.hasAttachments && <PaperclipIcon aria-label={t('hasAttachments')}/>}
                    <button type="button" className={styles.starButton}
                            aria-label={thread.starred ? t('unstar') : t('star')}
                            aria-pressed={thread.starred}
                            onClick={() => onStar(thread)}>
                        <StarIcon aria-hidden weight={thread.starred ? 'fill' : 'regular'}/>
                    </button>
                </span>
            </li>;
        })}
        {hasMore && <li ref={sentinel} className={styles.sentinel} aria-hidden>{loadingMore ? t('loadingMore') : ''}</li>}
    </ul>;
}
