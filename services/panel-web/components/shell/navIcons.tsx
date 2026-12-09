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
import {
    AtIcon,
    BookOpenTextIcon,
    BuildingsIcon,
    CalendarBlankIcon,
    ChatCircleDotsIcon,
    CheckSquareIcon,
    CheckSquareOffsetIcon,
    CoffeeIcon,
    EnvelopeSimpleIcon,
    FolderOpenIcon,
    GearSixIcon,
    HouseIcon,
    HourglassMediumIcon,
    IdentificationCardIcon,
    MoneyIcon,
    SquaresFourIcon,
    TrayIcon,
    UserPlusIcon,
    UsersThreeIcon,
} from "@phosphor-icons/react/ssr";
import type { NavIcon } from "@/components/shell/nav";

export const NAV_ICONS: Record<NavIcon, React.ReactNode> = {
    start: <HouseIcon aria-hidden/>,
    community: <CoffeeIcon aria-hidden/>,
    chat: <ChatCircleDotsIcon aria-hidden/>,
    dashboard: <SquaresFourIcon aria-hidden/>,
    profile: <IdentificationCardIcon aria-hidden/>,
    members: <UsersThreeIcon aria-hidden/>,
    requests: <TrayIcon aria-hidden/>,
    ending: <HourglassMediumIcon aria-hidden/>,
    bodies: <BuildingsIcon aria-hidden/>,
    fees: <MoneyIcon aria-hidden/>,
    recruitment: <UserPlusIcon aria-hidden/>,
    settings: <GearSixIcon aria-hidden/>,
    elections: <CheckSquareOffsetIcon aria-hidden/>,
    mail: <EnvelopeSimpleIcon aria-hidden/>,
    mentions: <AtIcon aria-hidden/>,
    tasks: <CheckSquareIcon aria-hidden/>,
    calendar: <CalendarBlankIcon aria-hidden/>,
    wiki: <BookOpenTextIcon aria-hidden/>,
    files: <FolderOpenIcon aria-hidden/>,
};
