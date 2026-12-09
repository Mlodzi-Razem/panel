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
import { getTranslations } from "next-intl/server";
import { electionStateTone } from "@/components/elections/format";
import { CandidaciesTab } from "@/components/elections/candidacies";
import { KkwOverviewTab, KkwRollTab, KkwTimelineTab } from "@/components/elections/kkw";
import { TrusteesTab } from "@/components/elections/trustees";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import { Badge, ExternalButton, Page } from "@/components/page/Page";
import { Tabs } from "@/components/ui/Blocks";
import { getElection } from "@/panel-api/elections/elections";
import { requireMe } from "@/panel-api/members/requireMe";

const COMMISSION_TABS = ['overview', 'roll', 'timeline', 'candidacies', 'trustees'] as const;
const VOTER_TABS = ['overview', 'candidacies', 'trustees'] as const;
type TabKey = typeof COMMISSION_TABS[number];

type SearchParams = Promise<Record<string, string | string[] | undefined>>;

export default async function ElectionPage({params, searchParams}: {
    params: Promise<{ id: string }>;
    searchParams: SearchParams;
}) {
    const me = await requireMe();
    if (!me) {
        return null;
    }

    const {id: rawId} = await params;
    if (!/^\d+$/.test(rawId)) {
        notFound();
    }
    const id = Number(rawId);

    const t = await getTranslations("elections");
    const result = await getElection(id);
    if (!result.ok) {
        if (result.error.status === 404) {
            notFound();
        }
        return <Page title={t("title")} backHref="/wybory" backLabel={t("title")}>
            <ApiErrorNotice error={result.error}/>
        </Page>;
    }

    const detail = result.data;
    const {election, access} = detail;
    const rawTab = (await searchParams)["tab"];
    const requested = Array.isArray(rawTab) ? rawTab[0] : rawTab;
    const TABS: readonly TabKey[] = access.commission ? COMMISSION_TABS : VOTER_TABS;
    const tab: TabKey = TABS.find(key => key === requested) ?? 'overview';
    const tabProps = {election, access, detail};

    return <Page title={election.title || t("untitled")}
                 backHref="/wybory"
                 backLabel={t("title")}
                 actions={<>
                     {election.state === 'VOTING' && detail.votingUrl
                         && <ExternalButton href={detail.votingUrl}>{t("vote")}</ExternalButton>}
                     <Badge tone={electionStateTone(election.state)}>{t(`states.${election.state}`)}</Badge>
                 </>}>
        <Tabs label={t("tabs.label")}
              items={TABS.map(key => ({
                  href: key === 'overview' ? `/wybory/${id}` : `/wybory/${id}?tab=${key}`,
                  label: t(`tabs.${key}`),
                  active: tab === key,
              }))}/>
        {tab === 'overview' && <KkwOverviewTab {...tabProps}/>}
        {tab === 'roll' && <KkwRollTab {...tabProps}/>}
        {tab === 'timeline' && <KkwTimelineTab {...tabProps}/>}
        {tab === 'candidacies' && <CandidaciesTab {...tabProps} memberId={me.member.id}/>}
        {tab === 'trustees' && <TrusteesTab {...tabProps}/>}
    </Page>;
}
