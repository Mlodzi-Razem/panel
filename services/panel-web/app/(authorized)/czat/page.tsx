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

import { notFound } from "next/navigation";
import { mailboxEnabled } from "@/config/env";
import Chat from "@/components/chat/Chat";
import { requireMe } from "@/panel-api/members/requireMe";

export const dynamic = "force-dynamic";

export default async function ChatPage({searchParams}: { searchParams: Promise<{ do?: string | string[] }> }) {
    if (!mailboxEnabled()) {
        notFound();
    }
    const me = await requireMe();
    if (!me) {
        return null;
    }
    const params = await searchParams;
    const direct = Array.isArray(params.do) ? params.do[0] : params.do;

    return <main>
        <Chat directEmail={direct ?? null}/>
    </main>;
}
