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

import React, { Suspense } from "react";
import Link from "next/link";
import { getTranslations } from "next-intl/server";
import { CoffeeIcon, GearIcon } from "@phosphor-icons/react/ssr";
import KawiarniaFeed from "@/components/community/KawiarniaFeed";
import KawiarniaSpaceLink from "@/components/community/KawiarniaSpaceLink";
import styles from "@/components/community/Kawiarnia.module.scss";
import { Page } from "@/components/page/Page";
import { CardSkeleton } from "@/components/ui/Skeleton";
import { CommunityTab, TABS } from "@/panel-api/community/community";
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

    return <Page title={t('title')} header={<header className={styles.header}>
        <div className={styles.headerTop}>
            <CoffeeIcon aria-hidden weight="duotone"/>
            <div className={styles.headerText}>
                <h1>{t('title')}</h1>
            </div>
            <div className={styles.headerActions}>
                <Suspense fallback={null}>
                    <KawiarniaSpaceLink tab={tab}/>
                </Suspense>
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
        <Suspense key={tab} fallback={<CardSkeleton lines={6}/>}>
            <KawiarniaFeed tab={tab} canManageBodies={me.canManageBodies}/>
        </Suspense>
    </Page>;
}
