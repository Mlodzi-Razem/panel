/*
 * Copyright (C) 2025 Stowarzyszenie Młodzi Razem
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

import { useEffect } from "react";
import { reloadHeld } from "@/components/pwa/reloadGuard";

const CHECK_MS = 5 * 60_000;

async function serverVersion(): Promise<string | null> {
    try {
        const response = await fetch("/api/version", {cache: "no-store"});
        if (!response.ok) {
            return null;
        }
        const body = await response.json() as { version?: string };
        return body.version ?? null;
    } catch {
        return null;
    }
}

export default function ServiceWorkerRegister() {
    useEffect(() => {
        if (process.env.NODE_ENV !== "production") {
            return;
        }
        const own = process.env.PANEL_BUILD_ID;
        let registration: ServiceWorkerRegistration | undefined;
        let stale = false;

        if ("serviceWorker" in navigator) {
            navigator.serviceWorker.register("/sw.js").then(r => {
                registration = r;
            }).catch(() => undefined);
        }

        const check = async () => {
            void registration?.update().catch(() => undefined);
            const version = await serverVersion();
            if (version && own && version !== own) {
                stale = true;
                if (document.visibilityState === "hidden" || reloadHeld()) {
                    return;
                }
                window.location.reload();
            }
        };

        const onVisible = () => {
            if (document.visibilityState === "visible") {
                if (stale && !reloadHeld()) {
                    window.location.reload();
                } else {
                    void check();
                }
            }
        };

        const timer = window.setInterval(() => {
            if (document.visibilityState === "hidden") {
                void check();
            }
        }, CHECK_MS);
        document.addEventListener("visibilitychange", onVisible);
        return () => {
            window.clearInterval(timer);
            document.removeEventListener("visibilitychange", onVisible);
        };
    }, []);

    return null;
}
