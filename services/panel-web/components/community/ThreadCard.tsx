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

import React from "react";
import { useTranslations } from "next-intl";
import { ArrowSquareOutIcon, CheckCircleIcon } from "@phosphor-icons/react/ssr";
import { ClearBestAnswer, MarkBestAnswer } from "@/components/community/BestAnswerControls";
import Attachments from "@/components/community/Attachments";
import ReactionBar from "@/components/community/ReactionBar";
import ReplyForm from "@/components/community/ReplyForm";
import { FormattedDate } from "@/components/members/format";
import { Badge, Card } from "@/components/page/Page";
import { CommunityThread } from "@/panel-api/community/community";
import styles from "./Kawiarnia.module.scss";

export default function ThreadCard({thread, nativeReplies, reactions}: {
    thread: CommunityThread;
    nativeReplies: boolean;
    reactions: boolean
}) {
    const t = useTranslations('kawiarnia');
    const headingId = `thread-${thread.id.replace(/[^A-Za-z0-9_-]/g, '-')}`;
    return <Card>
        <article className={styles.thread} aria-labelledby={headingId}>
            <div className={styles.threadMeta} id={headingId}>
                <Badge tone="info">{t(`kind.${thread.kind}`)}</Badge>
                {thread.topic && <Badge tone="neutral">#{thread.topic}</Badge>}
                <span>{thread.authorLabel}</span>
                <FormattedDate value={thread.createdAt}/>
            </div>
            {thread.text && <p className={styles.text}>{thread.text}</p>}
            <Attachments items={thread.attachments} label={t('attachment')}/>
            {thread.options.length > 0 && <ul className={styles.options} aria-label={t('pollOptions')}>
                {thread.options.map(o => <li key={o}>{o}</li>)}
            </ul>}
            <div className={styles.counts}>
                <span>{t('replies', {count: thread.replyCount})}</span>
                {thread.url && <a href={thread.url} target="_blank" rel="noopener noreferrer">
                    <ArrowSquareOutIcon aria-hidden/> {t('openThread')}
                    <span className={styles.srOnly}> {t('opensInNewTab')}</span>
                </a>}
            </div>
            <ReactionBar messageId={thread.messageId} reactions={thread.reactions} enabled={reactions}/>
            {thread.bestAnswer && <div className={styles.best}>
                <strong><CheckCircleIcon aria-hidden weight="fill"/>{t('bestAnswer')}</strong>
                <span className={styles.text}>{thread.bestAnswer.text}</span>
                <small>{thread.bestAnswer.authorLabel}</small>
                {thread.canMarkBestAnswer && <ClearBestAnswer threadId={thread.id}/>}
            </div>}
            {(thread.replies.length > 0 || nativeReplies) && <details className={styles.replies}>
                <summary>{t('showReplies', {count: thread.replyCount})}</summary>
                <ul>
                    {thread.replies.map(r => <li key={r.id}>
                        {r.text && <span className={styles.text}>{r.text}</span>}
                        <Attachments items={r.attachments} label={t('attachment')}/>
                        <small className={styles.threadMeta}>
                            {r.authorLabel} · <FormattedDate value={r.createdAt}/>
                        </small>
                        <ReactionBar messageId={r.id} reactions={r.reactions} enabled={reactions}/>
                        {thread.canMarkBestAnswer && thread.bestAnswer?.replyId !== r.id &&
                            <MarkBestAnswer threadId={thread.id} replyId={r.id}/>}
                    </li>)}
                </ul>
                {nativeReplies && <ReplyForm threadId={thread.id}/>}
            </details>}
        </article>
    </Card>;
}
