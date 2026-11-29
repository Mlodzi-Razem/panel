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

import "next-auth";
import "next-auth/jwt";

declare module "next-auth" {
    interface User {
        idp?: 'google' | 'entra';
        /**
         * The Google ID token of the sign-in, attached only by getPanelServerSession on the server and forwarded to
         * panel-api, which verifies it; never part of the session the browser can read.
         */
        googleIdToken?: string;
    }

    interface Session {
        user: {
            id: string;
            /** The identity provider that issued `id`: the Google `sub` or the Entra object ID. */
            idp: 'google' | 'entra';
            googleIdToken?: string;
            name?: string | null;
            email?: string | null;
            image?: string | null;
        };
    }
}

declare module "next-auth/jwt" {
    interface JWT {
        sub?: string;
        idp?: 'google' | 'entra';
        googleIdToken?: string;
    }
}
