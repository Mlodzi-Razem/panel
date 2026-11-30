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

import React, { Suspense, ViewTransition } from "react";
import SuspenseFallback from "@/app/SuspenseFallback";
import AppShell, { SidebarUser } from "@/components/shell/AppShell";
import { NavGroup } from "@/components/shell/nav";

export type PanelAppRootProps = React.PropsWithChildren<{ user: SidebarUser; groups: NavGroup[] }>;

/**
 * The application shell (top bar, menu, bottom navigation — see AppShell). Only the content area is wrapped in
 * <ViewTransition>: navigation cross-fades and slides the page, while the bar and the menu stay still.
 * The "page-fade" class is styled in app/theme/theme.scss; browsers without View Transitions navigate as usual.
 */
export default function PanelAppRoot({user, groups, children}: PanelAppRootProps) {
    return <AppShell user={user} groups={groups}>
        <ViewTransition default="page-fade">
            <Suspense fallback={<SuspenseFallback/>}>
                {children}
            </Suspense>
        </ViewTransition>
    </AppShell>;
}
