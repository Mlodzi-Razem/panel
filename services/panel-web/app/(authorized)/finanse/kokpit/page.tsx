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
import CockpitBoard from "@/components/cockpit/CockpitBoard";
import { forbidden } from "@/components/fees/guard";
import FeeTabs, { managesFees, readsFees } from "@/components/fees/FeeTabs";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import { Page } from "@/components/page/Page";
import { getCockpitCatalog, getDashboard, listDashboards } from "@/panel-api/finance/cockpit";
import { listDistricts } from "@/panel-api/members/members";
import { requireMe } from "@/panel-api/members/requireMe";
import { PERMISSIONS } from "@/panel-api/members/types";

type SearchParams = Promise<Record<string, string | string[] | undefined>>;

export default async function CockpitPage({searchParams}: { searchParams: SearchParams }) {
    const me = await requireMe();
    if (!me) {
        return null;
    }
    const t = await getTranslations('cockpit');
    if (!readsFees(me)) {
        return forbidden(t('title'));
    }
    const params = await searchParams;
    const requested = Number(params['d']);

    const [catalog, list, districts] = await Promise.all([getCockpitCatalog(), listDashboards(), listDistricts()]);
    const shell = (content: React.ReactNode) => <Page title={t('title')} subtitle={t('subtitle')}>
        <FeeTabs me={me} active="cockpit"/>
        {content}
    </Page>;

    if (!catalog.ok) {
        return shell(<ApiErrorNotice error={catalog.error}/>);
    }
    if (!list.ok) {
        return shell(<ApiErrorNotice error={list.error}/>);
    }
    const chosen = list.data.find(d => d.id === requested) ?? list.data[0];
    const current = chosen ? await getDashboard(chosen.id) : null;
    if (!current) {
        return shell(null);
    }
    if (!current.ok) {
        return shell(<ApiErrorNotice error={current.error}/>);
    }
    const readable = districts.ok ? districts.data.filter(d => d.permissions.includes(PERMISSIONS.feesRead)) : [];

    return shell(<CockpitBoard dashboards={list.data} current={current.data} catalog={catalog.data}
                               districts={readable.map(d => ({id: d.id, name: d.name}))}
                               canManage={managesFees(me)}/>);
}
