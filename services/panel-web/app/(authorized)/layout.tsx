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

import { redirect } from "next/navigation";
import { getTranslations } from "next-intl/server";
import { getPanelServerSession } from "@/auth/authOptions";
import { mailboxEnabled } from "@/config/env";
import PanelAppRoot from "@/app/PanelAppRoot";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import { Card, Page } from "@/components/page/Page";
import { NavGroup, NavItem } from "@/components/shell/nav";
import { getMe, hasPermission } from "@/panel-api/members/me";
import { listPendingChangeRequests } from "@/panel-api/members/changeRequests";
import { PERMISSIONS } from "@/panel-api/members/types";
import { getKkwAccess } from "@/panel-api/elections/workflow";
import { getQuickLinks } from "@/panel-api/start/start";
import React from "react";

const TASKS_URL = 'https://tasks.google.com/';

export default async function AuthorizedLayout({children}: React.PropsWithChildren<object>) {
    const session = await getPanelServerSession();

    if (!session || !session.user) {
        redirect('/login');
    }

    const me = await getMe();
    if (me.kind === 'unauthenticated') {
        redirect('/login');
    }

    const user = {
        name: session.user.name ?? session.user.email ?? '',
        email: session.user.email,
        image: session.user.image,
    };

    if (me.kind === 'linked') {
        const canDecide = hasPermission(me.me, PERMISSIONS.formalManage);
        const canReadFormal = hasPermission(me.me, PERMISSIONS.formalRead);
        const canReadRecruitment = hasPermission(me.me, PERMISSIONS.recruitmentRead);
        const canReadSuspensions = hasPermission(me.me, PERMISSIONS.suspensionsRead);
        const [pending,workspaceLinks,kkwAccess] = await Promise.all([
            canDecide ? listPendingChangeRequests() : null,
            mailboxEnabled() ? getQuickLinks() : null,
            getKkwAccess(),
        ]);
        const workspaceUrl = (key: string) => workspaceLinks?.ok
            ? workspaceLinks.data.links.find(link => link.key === key)?.url
            : undefined;
        const workspaceItems: NavItem[] = mailboxEnabled() ? [
            {href: TASKS_URL, labelKey: 'tasks', icon: 'tasks', external: true},
            ...([['calendar', 'calendar'], ['wiki', 'wiki'], ['drive', 'files']] as const).flatMap(([key, icon]) => {
                const href = workspaceUrl(key);
                return href ? [{href, labelKey: icon, icon, external: true} satisfies NavItem] : [];
            }),
        ] : [];

        const groups: NavGroup[] = [
            {
                labelKey: 'groupMine',
                items: [
                    {href: '/', labelKey: 'start', icon: 'start'},
                    {href: '/kawiarnia', labelKey: 'kawiarnia', icon: 'community'},
                    ...(mailboxEnabled() ? [{
                        href: '/poczta', labelKey: 'mail', icon: 'mail' as const, live: 'mail' as const,
                    }] : []),
                    ...(mailboxEnabled() ? [{href: '/czat', labelKey: 'chat', icon: 'chat' as const}] : []),
                    ...(mailboxEnabled() ? [{href: '/czat/wzmianki', labelKey: 'mentions', icon: 'mentions' as const}] : []),
                    ...workspaceItems,
                    {href: '/panel', labelKey: 'dashboard', icon: 'dashboard'},
                    {href: '/user', labelKey: 'user', icon: 'profile'},
                ],
            },
            {
                labelKey: 'groupOrganisation',
                items: [
                    ...(me.me.canSeeMembers ? [{href: '/members', labelKey: 'members', icon: 'members' as const}] : []),
                    ...(canDecide ? [{
                        href: '/members/change-requests',
                        labelKey: 'changeRequests',
                        icon: 'requests' as const,
                        badge: pending?.ok ? pending.data.length : undefined,
                    }] : []),
                    ...(canReadFormal ? [{href: '/members/ending', labelKey: 'ending', icon: 'ending' as const}] : []),
                    {href: '/bodies', labelKey: 'bodies', icon: 'bodies'},
                    {href: '/wybory/portal', labelKey: 'elections', icon: 'elections' as const},
                    ...(kkwAccess.ok && kkwAccess.data.read ? [{href: '/wybory', labelKey: 'kkwPanel', icon: 'elections' as const}] : []),
                    ...(canReadSuspensions ? [{href: '/suspensions', labelKey: 'suspensions', icon: 'ending' as const}] : []),
                    ...(canReadRecruitment ? [{
                        href: '/rekrutacja', labelKey: 'recruitment', icon: 'recruitment' as const,
                    }] : []),
                    ...(kkwAccess.ok && (kkwAccess.data.canSubmitRequest || kkwAccess.data.read) ? [{href: '/wybory/wnioski', labelKey: 'electionRequests', icon: 'requests' as const}] : []),
                ],
            },
            {
                labelKey: 'groupFinance',
                items: [
                    {href: '/fees', labelKey: 'fees', icon: 'fees'},
                    ...(hasPermission(me.me, PERMISSIONS.feesRead)
                        ? [{href: '/finanse/kokpit', labelKey: 'cockpit', icon: 'fees' as const}] : []),
                ],
            },
            {
                labelKey: 'groupSettings',
                items: hasPermission(me.me, PERMISSIONS.organsAdmin)
                    ? [{href: '/ustawienia/organy', labelKey: 'organKinds', icon: 'settings' as const}]
                    : [],
            },
        ];

        return <PanelAppRoot user={user} groups={groups}>
            {children}
        </PanelAppRoot>;
    }

    const t = await getTranslations('notLinked');
    return <PanelAppRoot user={user} groups={[]}>
        <Page title={me.kind === 'unlinked' ? t('title') : t('errorTitle')}>
            {me.kind === 'unlinked'
                ? <Card><p>{t('body')}</p></Card>
                : <ApiErrorNotice error={me.error}/>}
        </Page>
    </PanelAppRoot>;
}
