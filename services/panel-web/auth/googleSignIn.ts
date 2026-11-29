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

/** The claims of a Google ID token / OpenID profile that decide whether an account may sign in. */
export type GoogleProfileClaims = {
    sub?: unknown;
    email?: unknown;
    email_verified?: unknown;
    hd?: unknown;
};

/**
 * Whether a Google profile belongs to the association's Workspace: a subject, a verified e-mail whose domain is the
 * Workspace domain, and the hosted-domain claim `hd` equal to it. The `hd` request parameter only pre-selects the
 * account chooser in the browser, so the claims are checked here, on the server, for every sign-in.
 */
export function isWorkspaceProfile(profile: GoogleProfileClaims | undefined, workspaceDomain: string): boolean {
    if (!profile) {
        return false;
    }

    const domain = workspaceDomain.trim().toLowerCase();
    const email = typeof profile.email === 'string' ? profile.email.trim().toLowerCase() : '';
    const hd = typeof profile.hd === 'string' ? profile.hd.trim().toLowerCase() : '';

    return domain.length > 0
        && typeof profile.sub === 'string' && profile.sub.length > 0
        && profile.email_verified === true
        && hd === domain
        && email.length > domain.length + 1
        && email.endsWith('@' + domain)
        && email.indexOf('@') === email.lastIndexOf('@');
}

/**
 * The ID token when it has not expired (with a minute of margin), otherwise undefined: panel-api verifies it only to
 * link a first sign-in, and an expired token would only be rejected there.
 */
export function freshIdToken(idToken: unknown, nowSeconds: number = Math.floor(Date.now() / 1000)): string | undefined {
    if (typeof idToken !== 'string') {
        return undefined;
    }

    const parts = idToken.split('.');
    if (parts.length !== 3) {
        return undefined;
    }

    try {
        const payload = JSON.parse(Buffer.from(parts[1], 'base64url').toString('utf8')) as { exp?: unknown };
        return typeof payload.exp === 'number' && payload.exp > nowSeconds + 60 ? idToken : undefined;
    } catch {
        return undefined;
    }
}
