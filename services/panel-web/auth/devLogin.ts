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

import CredentialsProvider from "next-auth/providers/credentials";
import type { User } from "next-auth";
import { Provider } from "next-auth/providers/index";

export const DEV_LOGIN_PROVIDER = 'dev-login';

export function isDevLoginEnabled(): boolean {
    return process.env.NODE_ENV !== 'production'
        && process.env.PANEL_DEV_LOGIN === 'true';
}

export function devLoginProvider(): Provider | null {
    if (!isDevLoginEnabled()) {
        return null;
    }

    return CredentialsProvider({
        id: DEV_LOGIN_PROVIDER,
        name: 'Panel dev login',
        credentials: {email: {type: 'text'}},
        async authorize(credentials) {
            const email = (credentials?.email ?? '').trim().toLowerCase();
            if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email)) {
                return null;
            }
            const user: User = {id: `dev-${email}`, name: email, email};
            return user;
        },
    });
}
