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
import { getTranslations } from "next-intl/server";
import { ArrowSquareOutIcon, CoffeeIcon, FolderOpenIcon, GearIcon } from "@phosphor-icons/react/ssr";
import Composer from "@/components/community/Composer";
import ConnectGoogleButton from "@/components/community/ConnectGoogleButton";
import ThreadCard from "@/components/community/ThreadCard";
import styles from "@/components/community/Kawiarnia.module.scss";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import { Card, Notice, Page } from "@/components/page/Page";
import { EmptyState } from "@/components/ui/Blocks";
import { CommunityTab, getCommunityFeed, TABS } from "@/panel-api/community/community";
import { requireMe } from "@/panel-api/members/requireMe";

type SearchParams = Promise<Record<string, string | string[] | undefined>>;

export default async function KawiarniaPage({searchParams}: { searchParams: SearchParams }) {
    const me = await requireMe();
    if (!me) {
        return null;
    }
    const t = await getTranslations('kawiarnia');
    const raw = (await searchParams)['tab'];
    const tab: CommunityTab = TABS.find(x => x === (Array.isArray(raw) ? raw[0] : raw)) ?? 'ALL';
    const result = await getCommunityFeed(tab);

    if (!result.ok) {
        return <Page title={t('title')}><ApiErrorNotice error={result.error}/></Page>;
    }

    const feed = result.data;

    const degraded = feed.status !== 'OK';
    const demo = feed.mode === 'DEMO';

    return <Page title={t('title')} header={<header className={styles.header}>
        <div className={styles.headerTop}>
            <CoffeeIcon aria-hidden weight="duotone"/>
            <div className={styles.headerText}>
                <h1>{t('title')}</h1>
            </div>
            <div className={styles.headerActions}>
                {feed.spaceUrl && <a href={feed.spaceUrl} target="_blank" rel="noopener noreferrer">
                    <ArrowSquareOutIcon aria-hidden/> {t('openInChat')}
                    <span className={styles.srOnly}> {t('opensInNewTab')}</span>
                </a>}
                {me.canManageBodies && <Link href="/kawiarnia/ustawienia"><GearIcon aria-hidden/> {t('settings')}</Link>}
            </div>
        </div>
        <nav className={styles.tabs} aria-label={t('tabsLabel')}>
            {TABS.map(x => <Link key={x}
                                 href={x === 'ALL' ? '/kawiarnia' : `/kawiarnia?tab=${x}`}
                                 className={styles.tab}
                                 aria-current={x === tab ? 'page' : undefined}
                                 scroll={false}>
                {t(`tabs.${x}`)}
            </Link>)}
        </nav>
    </header>}>
        {(degraded || demo) && <Notice tone={degraded && feed.status !== 'NOT_CONFIGURED' ? 'warning' : 'info'} role="status">
            {degraded && <strong>{t(`banner.${feed.status}`)}</strong>}
            {demo && <p>{t('demoData')}</p>}
            {feed.status === 'MISSING' && me.canManageBodies && <p><Link href="/kawiarnia/ustawienia">{t('banner.fix')}</Link></p>}
            {feed.status === 'GRANT_REQUIRED' && <p><ConnectGoogleButton/></p>}
        </Notice>}
        <div className={styles.columns}>
            <div className={styles.column}>
                {feed.canCompose && <Card><Composer/></Card>}
                {feed.threads.length === 0
                    ? <Card><EmptyState icon={<CoffeeIcon aria-hidden/>} title={t(`empty.${feed.status}`)}/></Card>
                    : feed.threads.map(thread => <ThreadCard key={thread.id} thread={thread} nativeReplies={feed.nativeReplies}
                                                                       reactions={feed.nativeReplies && feed.binding?.provider === 'GOOGLE_CHAT'}/>)}
            </div>
            <aside className={styles.column} aria-label={t('sidebar')}>
                {feed.binding?.driveFolderUrl && <Card title={t('aboutTitle')}>
                    <a href={feed.binding.driveFolderUrl} target="_blank" rel="noopener noreferrer">
                        <FolderOpenIcon aria-hidden/> {t('sharedFiles')}
                        <span className={styles.srOnly}> {t('opensInNewTab')}</span>
                    </a>
                </Card>}
                <Card title={t('topicsTitle')}>
                    {feed.sidebar.topics.length === 0
                        ? <p>{t('topicsEmpty')}</p>
                        : <ul className={styles.sideList}>
                            {feed.sidebar.topics.map(x => <li key={x.topic}>#{x.topic} · {t('threadsCount', {count: x.threads})}</li>)}
                        </ul>}
                </Card>
                <Card title={t('unansweredTitle')}>
                    {feed.sidebar.unanswered.length === 0
                        ? <p>{t('unansweredEmpty')}</p>
                        : <ul className={styles.sideList}>
                            {feed.sidebar.unanswered.map(x => <li key={x.id}>{x.text.slice(0, 90)}{x.text.length > 90 ? '…' : ''}</li>)}
                        </ul>}
                </Card>
            </aside>
        </div>
    </Page>;
}
