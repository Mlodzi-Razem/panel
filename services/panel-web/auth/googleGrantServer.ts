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

import { mintServiceToken } from "@/panel-api/serviceToken";
import env from "@/config/env";

export const GOOGLE_PANEL_SCOPES = [
    'https://www.googleapis.com/auth/gmail.modify',
    'https://www.googleapis.com/auth/chat.spaces.readonly',
    'https://www.googleapis.com/auth/chat.spaces.create',
    'https://www.googleapis.com/auth/chat.messages',
    'https://www.googleapis.com/auth/chat.memberships',
    'https://www.googleapis.com/auth/chat.users.readstate',
] as const;

export const GOOGLE_SIGN_IN_SCOPE = ['openid', 'email', 'profile', ...GOOGLE_PANEL_SCOPES].join(' ');

type GrantInput = {
    sub: string;
    email?: string | null;
    name?: string | null;
    idToken?: string;
    refreshToken?: string;
    scope?: string;
};

function grantUrl(): string {
    const base = env.PANEL_API_URL;
    return base.endsWith('/') ? base + 'me/google-grant' : base + '/me/google-grant';
}

export async function storeGoogleGrant(input: GrantInput): Promise<void> {
    if (!input.refreshToken || !input.idToken) {
        return;
    }

    const granted = (input.scope ?? '').split(/\s+/)
        .filter(scope => (GOOGLE_PANEL_SCOPES as readonly string[]).includes(scope));
    if (granted.length === 0) {
        return;
    }

    try {
        const token = mintServiceToken({
            id: input.sub,
            idp: 'google',
            email: input.email,
            name: input.name,
            googleIdToken: input.idToken,
        });
        await fetch(grantUrl(), {
            method: 'PUT',
            headers: {
                'Authorization': `Bearer ${token}`,
                'Content-Type': 'application/json',
                'Accept': 'application/json',
            },
            body: JSON.stringify({refreshToken: input.refreshToken, scopes: granted}),
            cache: 'no-store',
        });
    } catch {
        return;
    }
}
