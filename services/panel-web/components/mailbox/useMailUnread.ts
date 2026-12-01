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

"use client";

import { useEffect, useState } from "react";
import { fetchUnread } from "@/components/mailbox/mailClient";

export const MAILBOX_CHANGED_EVENT = 'panel:mailbox-changed';

const POLL_MS = 60_000;

export function useMailUnread(enabled: boolean): number {
    const [unread, setUnread] = useState(0);

    useEffect(() => {
        if (!enabled) {
            return;
        }
        let alive = true;
        let source: EventSource | null = null;
        let timer: ReturnType<typeof setInterval> | null = null;
        let last = -1;

        const apply = (value: number) => {
            if (alive) {
                setUnread(value);
                if (last !== -1 && last !== value) {
                    window.dispatchEvent(new CustomEvent(MAILBOX_CHANGED_EVENT, {detail: {inbox: value}}));
                }
                last = value;
            }
        };

        const poll = async () => {
            if (document.visibilityState !== 'visible') {
                return;
            }
            try {
                const result = await fetchUnread();
                apply(result.inbox);
            } catch {
                return;
            }
        };

        const startPolling = () => {
            if (timer === null) {
                timer = setInterval(() => void poll(), POLL_MS);
            }
        };

        void poll();

        if (typeof EventSource !== 'undefined') {
            source = new EventSource('/api/poczta/events');
            source.addEventListener('unread', event => {
                try {
                    const data = JSON.parse((event as MessageEvent<string>).data) as { inbox?: number };
                    if (typeof data.inbox === 'number') {
                        apply(data.inbox);
                    }
                } catch {
                    return;
                }
            });
            source.onerror = () => {
                source?.close();
                source = null;
                startPolling();
            };
        } else {
            startPolling();
        }

        const onVisible = () => void poll();
        document.addEventListener('visibilitychange', onVisible);

        return () => {
            alive = false;
            source?.close();
            if (timer !== null) {
                clearInterval(timer);
            }
            document.removeEventListener('visibilitychange', onVisible);
        };
    }, [enabled]);

    return unread;
}
