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
import AnnouncementsCard from "@/components/start/AnnouncementsCard";
import CafePreview from "@/components/start/CafePreview";
import EventsCard from "@/components/start/EventsCard";
import MyAffairs from "@/components/start/MyAffairs";
import QuickLinks from "@/components/start/QuickLinks";
import UrgentBanner from "@/components/start/UrgentBanner";
import Hero from "@/components/start/Hero";
import styles from "@/components/start/Start.module.scss";
import { memberName } from "@/components/members/format";
import { Page } from "@/components/page/Page";
import { getCommunityFeed } from "@/panel-api/community/community";
import { getMyFees } from "@/panel-api/fees/fees";
import { hasPermission } from "@/panel-api/members/me";
import { requireMe } from "@/panel-api/members/requireMe";
import { getRecruitmentViewCounts } from "@/panel-api/members/recruitment";
import { BodyFunction, PERMISSIONS } from "@/panel-api/members/types";
import { getAnnouncements, getEvents, getQuickLinks } from "@/panel-api/start/start";

function currentFunctions(functions: BodyFunction[]): BodyFunction[] {
    const now = new Date().toISOString().slice(0, 10);
    return functions.filter(f => !f.validTo || f.validTo >= now);
}

/**
 * The home page after sign-in. Every block loads on its own: a failing one is replaced by a short notice and never
 * takes the page down. The earlier dashboard ("Pulpit") lives at /panel.
 */
export default async function StartPage() {
    const me = await requireMe();
    if (!me) {
        return null;
    }

    const t = await getTranslations('start');
    const canSeeRecruitment = hasPermission(me, PERMISSIONS.recruitmentRead);

    const [links, news, events, cafe, fees, recruitment] = await Promise.all([
        getQuickLinks(),
        getAnnouncements(10),
        getEvents(4),
        getCommunityFeed('ALL'),
        getMyFees(),
        canSeeRecruitment ? getRecruitmentViewCounts() : Promise.resolve(null),
    ]);

    const firstName = String(me.member.fields['preferredNameFirst'] ?? '').trim() || memberName(me.member.fields);
    const district = me.member.affiliations?.find(a => a.kind === 'PRIMARY')?.districtName ?? null;

    const hero = <Hero name={firstName}
                       district={district}
                       functions={currentFunctions(me.member.bodyFunctions)}
                       now={new Date().toISOString()}>
        <QuickLinks links={links.ok ? links.data.links : []}/>
    </Hero>;

    return <Page title={t('title')} header={hero}>
        {news.ok && news.data.urgent && <UrgentBanner announcement={news.data.urgent}/>}
        <div className={styles.columns}>
            <div className={styles.column}>
                <CafePreview feed={cafe.ok ? cafe.data : null}/>
                {news.ok && <AnnouncementsCard news={news.data}/>}
            </div>
            <div className={styles.column}>
                <MyAffairs fees={fees.ok ? fees.data : null}
                           recruitment={recruitment?.ok ? recruitment.data : null}/>
                <EventsCard events={events.ok ? events.data : null}/>
            </div>
        </div>
    </Page>;
}
