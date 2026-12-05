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
import { getTranslations } from "next-intl/server";
import { BindingRow, ConnectForm, NationalChannels } from "@/components/community/BindingsAdmin";
import styles from "@/components/community/Kawiarnia.module.scss";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import { Card, Notice, Page } from "@/components/page/Page";
import { listBindings, listNationalChannels } from "@/panel-api/community/community";
import { requireMe } from "@/panel-api/members/requireMe";

export default async function KawiarniaSettingsPage() {
    const me = await requireMe();
    if (!me) {
        return null;
    }
    const t = await getTranslations('kawiarnia.admin');

    if (!me.canManageBodies) {
        return <Page title={t('title')} backHref="/kawiarnia" backLabel={t('back')}>
            <Notice tone="warning">{t('adminOnly')}</Notice>
        </Page>;
    }

    const [result, channels] = await Promise.all([listBindings(), listNationalChannels()]);
    const all = result.ok ? result.data : [];
    const live = all.filter(binding => binding.state !== 'ARCHIVED');
    const archived = all.filter(binding => binding.state === 'ARCHIVED');

    return <Page title={t('title')} backHref="/kawiarnia" backLabel={t('back')}>
        <Card title={t('channelsTitle')}>
            {channels.ok ? <NationalChannels channels={channels.data}/> : <ApiErrorNotice error={channels.error}/>}
        </Card>
        <Card title={t('connectTitle')}>
            <ConnectForm/>
        </Card>
        <Card title={t('listTitle')}>
            {!result.ok
                ? <ApiErrorNotice error={result.error}/>
                : live.length === 0
                    ? <p>{t('empty')}</p>
                    : <ul className={styles.bindingList}>
                        {live.map(binding => <BindingRow key={binding.id} binding={binding} importEnabled={false}/>)}
                    </ul>}
            {archived.length > 0 && <details>
                <summary>{t('archivedTitle', {count: archived.length})}</summary>
                <ul className={styles.bindingList}>
                    {archived.map(binding => <BindingRow key={binding.id} binding={binding} importEnabled={false}/>)}
                </ul>
            </details>}
        </Card>
    </Page>;
}
