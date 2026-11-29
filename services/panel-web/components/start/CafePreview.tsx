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
import Link from "next/link";
import { useTranslations } from "next-intl";
import { ChatsCircleIcon } from "@phosphor-icons/react/ssr";
import { FormattedDate } from "@/components/members/format";
import { Badge, Card, Notice } from "@/components/page/Page";
import { EmptyState } from "@/components/ui/Blocks";
import { CommunityFeed } from "@/panel-api/community/community";
import styles from "./Start.module.scss";

export default function CafePreview({feed}: { feed: CommunityFeed | null }) {
    const t = useTranslations('start');
    const tk = useTranslations('kawiarnia');
    const threads = feed?.threads.slice(0, 3) ?? [];
    return <Card id="start-cafe" title={t('cafeTitle')}
                 actions={<Link href="/kawiarnia" className={styles.cafeMeta}>{t('cafeAll')}</Link>}>
        {feed === null
            ? <Notice tone="warning" role="status">{t('cafeUnavailable')}</Notice>
            : <>
                {(feed.status === 'MISSING' || feed.status === 'UNAVAILABLE') &&
                    <Notice tone="warning" role="status">{tk(`banner.${feed.status}`)}</Notice>}
                {threads.length === 0
                    ? <EmptyState icon={<ChatsCircleIcon aria-hidden/>} title={tk(`empty.${feed.status}`)}/>
                    : <ul className={styles.cafe}>
                        {threads.map(thread => <li key={thread.id}>
                            <div className={styles.meta}>
                                <Badge tone="info">{tk(`kind.${thread.kind}`)}</Badge>
                                {thread.topic && <Badge tone="neutral">#{thread.topic}</Badge>}
                            </div>
                            <p className={styles.cafeText}>{thread.text}</p>
                            <span className={styles.cafeMeta}>
                                <span>{thread.authorLabel}</span>
                                <FormattedDate value={thread.createdAt}/>
                                <span>{tk('replies', {count: thread.replyCount})}</span>
                                <span>{tk('reactions', {count: thread.reactionCount})}</span>
                            </span>
                        </li>)}
                    </ul>}
            </>}
    </Card>;
}
