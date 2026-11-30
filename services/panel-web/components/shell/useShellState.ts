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

import { useSyncExternalStore } from "react";

const COLLAPSED_KEY = 'panel.sidebar.collapsed';
const MOBILE_QUERY = '(max-width: 767px)';
const listeners = new Set<() => void>();

function subscribeCollapsed(callback: () => void) {
    listeners.add(callback);
    window.addEventListener('storage', callback);
    return () => {
        listeners.delete(callback);
        window.removeEventListener('storage', callback);
    };
}

function readCollapsed(): boolean {
    try {
        return window.localStorage.getItem(COLLAPSED_KEY) === '1';
    } catch {
        return false;
    }
}

/** Sidebar collapsed to icons (desktop only); remembered in localStorage, the server render is always expanded. */
export function useSidebarCollapsed(): [boolean, (value: boolean) => void] {
    const collapsed = useSyncExternalStore(subscribeCollapsed, readCollapsed, () => false);
    const setCollapsed = (value: boolean) => {
        try {
            window.localStorage.setItem(COLLAPSED_KEY, value ? '1' : '0');
        } catch {
            // storage unavailable (private mode): the state then lasts only until reload
        }
        listeners.forEach(listener => listener());
    };
    return [collapsed, setCollapsed];
}

function subscribeMobile(callback: () => void) {
    const query = window.matchMedia(MOBILE_QUERY);
    query.addEventListener('change', callback);
    return () => query.removeEventListener('change', callback);
}

/** True below 768 px, where the menu is a drawer and the bottom navigation is shown. */
export function useIsMobile(): boolean {
    return useSyncExternalStore(subscribeMobile, () => window.matchMedia(MOBILE_QUERY).matches, () => false);
}
