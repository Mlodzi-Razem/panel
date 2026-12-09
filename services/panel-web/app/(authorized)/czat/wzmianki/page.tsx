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
import { notFound } from "next/navigation";
import { AtIcon } from "@phosphor-icons/react/ssr";
import { getTranslations } from "next-intl/server";
import { mailboxEnabled } from "@/config/env";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import NotificationItem from "@/components/notifications/NotificationItem";
import styles from "@/components/notifications/Notifications.module.scss";
import { Page } from "@/components/page/Page";
import { EmptyState, Pagination } from "@/components/ui/Blocks";
import { requireMe } from "@/panel-api/members/requireMe";
import { listNotifications } from "@/panel-api/notifications/notifications";

export const dynamic = "force-dynamic";

type SearchParams = Promise<Record<string, string | string[] | undefined>>;

const SIZE = 20;

export default async function MentionsPage({searchParams}: { searchParams: SearchParams }) {
    if (!mailboxEnabled()) {
        notFound();
    }
    const me = await requireMe();
    if (!me) {
        return null;
    }
    const t = await getTranslations('mentions');
    const params = await searchParams;
    const rawPage = Array.isArray(params['page']) ? params['page'][0] : params['page'];
    const page = Math.max(0, Number.parseInt(rawPage ?? '0', 10) || 0);
    const result = await listNotifications(page, SIZE, false, 'MENTIONS');

    if (!result.ok) {
        return <Page title={t('title')}><ApiErrorNotice error={result.error}/></Page>;
    }

    const data = result.data;

    return <Page title={t('title')}>
        {data.items.length === 0
            ? <EmptyState icon={<AtIcon aria-hidden weight="duotone"/>} title={t('empty')}/>
            : <ul className={styles.list}>
                {data.items.map(n => <NotificationItem key={n.id} notification={n}/>)}
            </ul>}
        {data.totalPages > 1 && <Pagination page={data.page} totalPages={data.totalPages}
                                            totalItems={data.totalItems} size={SIZE} defaultSize={SIZE}
                                            hrefFor={target => `/czat/wzmianki?page=${target}`}
                                            sizeOptions={[SIZE]}/>}
    </Page>;
}
