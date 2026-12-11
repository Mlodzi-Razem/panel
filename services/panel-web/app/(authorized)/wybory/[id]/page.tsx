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
import { notFound, redirect } from "next/navigation";
import { getTranslations } from "next-intl/server";
import { electionStateTone } from "@/components/elections/format";
import { CandidaciesTab } from "@/components/elections/candidacies";
import { KkwOverviewTab, KkwRollTab, KkwTimelineTab } from "@/components/elections/kkw";
import { TrusteesTab } from "@/components/elections/trustees";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import { Badge, ExternalButton, LinkButton, Page } from "@/components/page/Page";
import { Tabs } from "@/components/ui/Blocks";
import KkwAdmin, { LanternReview } from "@/components/elections/KkwAdmin";
import { getKkwAdmin,getKkwAccess } from "@/panel-api/elections/workflow";
import { getElection, listCandidacies } from "@/panel-api/elections/elections";
import { requireMe } from "@/panel-api/members/requireMe";

const COMMISSION_TABS = ['overview', 'candidacies', 'lanterns', 'roll', 'trustees', 'kkwWorkflow', 'timeline'] as const;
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

    const commissionAccess=await getKkwAccess();
    if(!commissionAccess.ok||!commissionAccess.data.read)redirect(`/wybory/portal/${id}`);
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
    if(!access.commission)redirect(`/wybory/portal/${id}`);
    const rawTab = (await searchParams)["tab"];
    const requested = Array.isArray(rawTab) ? rawTab[0] : rawTab;
    const TABS: readonly TabKey[] = access.commission ? COMMISSION_TABS : VOTER_TABS;
    const tab: TabKey = TABS.find(key => key === requested) ?? 'overview';
    const tabProps = {election, access, detail};

    const workflow = tab === 'kkwWorkflow' || tab === 'lanterns' ? await getKkwAdmin(id) : null;
    const candidates = tab === 'lanterns' ? await listCandidacies(id) : null;
    return <Page title={election.title || t("untitled")}
                 backHref="/wybory"
                 backLabel={t("title")}
                 actions={<>
                     {election.state === 'VOTING' && detail.votingUrl
                         && <ExternalButton href={detail.votingUrl}>{t("vote")}</ExternalButton>}
                     {election.state !== 'DRAFT' && election.state !== 'CANCELLED' && <LinkButton href={`/wybory/portal/${id}`}>Strona wyborów (portal)</LinkButton>}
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
        {tab === 'kkwWorkflow' && workflow && (workflow.ok
            ? <KkwAdmin id={id} data={workflow.data} manage={access.canManage}
                  editable={!['CANCELLED', 'RESULT_PUBLISHED'].includes(election.state)}/>
            : <ApiErrorNotice error={workflow.error}/>)}
        {tab === 'lanterns' && workflow && candidates && (workflow.ok && candidates.ok
            ? <LanternReview id={id} data={workflow.data} candidates={candidates.data}
                manage={workflow.data.canManageLanterns} currentMemberId={me.member.id}/>
            : !workflow.ok ? <ApiErrorNotice error={workflow.error}/> : !candidates.ok ? <ApiErrorNotice error={candidates.error}/> : null)}
    </Page>;
}
