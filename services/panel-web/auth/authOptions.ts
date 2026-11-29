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

import AzureADProvider from "next-auth/providers/azure-ad";
import GoogleProvider from "next-auth/providers/google";
import CredentialsProvider from "next-auth/providers/credentials";
import { CookiesOptions, getServerSession, NextAuthOptions, Session } from "next-auth";
import { getToken } from "next-auth/jwt";
import { cookies as requestCookies, headers as requestHeaders } from "next/headers";
import type { NextApiRequest } from "next";
import { Provider } from "next-auth/providers/index";
import { entraConfig, googleConfig, identityProvider } from "@/config/env";
import { verifyTeamsSsoToken } from "@/auth/teamsSso";
import { ENTRA_PROVIDER, GOOGLE_PROVIDER, TEAMS_SSO_PROVIDER } from "@/auth/providers";
import { freshIdToken, GoogleProfileClaims, isWorkspaceProfile } from "@/auth/googleSignIn";
import { DEV_LOGIN_PROVIDER, devLoginProvider } from "@/auth/devLogin";
import { CLIENT_ASSERTION_TYPE, entraClientAssertion } from "@/auth/entraClientAssertion";

// PANEL_IDENTITY_PROVIDER picks one provider family: "entra" (the default) = Microsoft 365 in the browser and Teams
// SSO; "google" = Google Workspace. The other family is dormant: not registered, not accepted at sign-in.
const identity = identityProvider();
const entra = identity === 'entra' ? entraConfig() : undefined;
const google = identity === 'google' ? googleConfig() : undefined;

export function isEntraSignInEnabled(): boolean {
    return !!(entra?.clientCertificate || entra?.clientSecret);
}

/** Google Workspace sign-in is the configured identity provider and has its OAuth client. */
export function isGoogleSignInEnabled(): boolean {
    return !!google;
}

export function activeIdentityProvider(): 'entra' | 'google' {
    return identity;
}

/**
 * Browser sign-in with Google Workspace. `hd` only steers the account chooser to the Workspace domain; the claims
 * are enforced in the signIn callback (isWorkspaceProfile).
 */
function googleBrowserProvider(config: NonNullable<typeof google>): Provider {
    return GoogleProvider({
        clientId: config.clientId,
        clientSecret: config.clientSecret,
        authorization: {params: {scope: 'openid email profile', prompt: 'select_account', hd: config.workspaceDomain}},
    });
}

/**
 * Browser sign-in with Microsoft 365. A certificate (the tenant blocks client secrets) authenticates the code
 * exchange with a signed client assertion sent in the token request body; otherwise the client secret is used.
 */
function entraBrowserProvider(config: NonNullable<typeof entra>): Provider | undefined {
    const authorization = {params: {scope: 'openid profile email', prompt: 'select_account'}};
    const certificate = config.clientCertificate;

    if (certificate) {
        return AzureADProvider({
            clientId: config.clientId,
            clientSecret: '',
            tenantId: config.tenantId,
            authorization,
            client: {token_endpoint_auth_method: 'none'},
            token: {
                async request({client, params, checks, provider}) {
                    const exchangeBody = {
                        client_assertion_type: CLIENT_ASSERTION_TYPE,
                        client_assertion: await entraClientAssertion(config.tenantId, config.clientId, certificate),
                    };
                    const tokens = provider.idToken
                        ? await client.callback(provider.callbackUrl, params, checks, {exchangeBody})
                        : await client.oauthCallback(provider.callbackUrl, params, checks, {exchangeBody});
                    return {tokens};
                },
            },
        });
    }

    if (config.clientSecret) {
        return AzureADProvider({
            clientId: config.clientId,
            clientSecret: config.clientSecret,
            tenantId: config.tenantId,
            authorization,
        });
    }

    return undefined;
}

function providers(): Provider[] {
    const list: Provider[] = [];

    const entraBrowser = entra ? entraBrowserProvider(entra) : undefined;
    if (entraBrowser) {
        list.push(entraBrowser);
    }

    if (google) {
        list.push(googleBrowserProvider(google));
    }

    if (entra) {
        list.push(CredentialsProvider({
            id: TEAMS_SSO_PROVIDER,
            name: 'Microsoft Teams',
            credentials: {token: {type: 'text'}},
            async authorize(credentials) {
                const token = credentials?.token;
                if (!token) {
                    return null;
                }
                const user = await verifyTeamsSsoToken(token, entra);
                return user ? {id: user.oid, name: user.name, email: user.username} : null;
            },
        }));
    }

    const devLogin = devLoginProvider();
    if (devLogin) {
        list.push(devLogin);
    }

    return list;
}

/**
 * Inside the Teams frame panel-web is a third-party site, so the cookies that carry the sign-in must be
 * `SameSite=None` and partitioned (CHIPS) by the top-level site. Plain HTTP (local development) keeps the defaults.
 */
function cookies(): Partial<CookiesOptions> | undefined {
    if (!(process.env.NEXTAUTH_URL ?? '').startsWith('https://')) {
        return undefined;
    }

    const options = {httpOnly: true, sameSite: 'none' as const, path: '/', secure: true, partitioned: true};
    return {
        sessionToken: {name: '__Secure-next-auth.session-token', options},
        callbackUrl: {name: '__Secure-next-auth.callback-url', options},
        csrfToken: {name: '__Host-next-auth.csrf-token', options},
    };
}

const authOptions = {
    providers: providers(),
    cookies: cookies(),
    session: {
        strategy: 'jwt',
        maxAge: 12 * 60 * 60,
        updateAge: 60 * 60,
    },
    callbacks: {
        async signIn({account, profile}) {
            switch (account?.provider) {
                case ENTRA_PROVIDER:
                    return !!entra && (profile as { tid?: string } | undefined)?.tid === entra.tenantId;
                case TEAMS_SSO_PROVIDER:
                    return !!entra;
                case GOOGLE_PROVIDER:
                    return !!google && isWorkspaceProfile(profile as GoogleProfileClaims | undefined, google.workspaceDomain);
                case DEV_LOGIN_PROVIDER:
                    // double gate: even if the provider somehow registers in a production image,
                    // a sign-in is refused unless the dev gate is open right now
                    return process.env.NODE_ENV !== 'production'
                        && process.env.PANEL_DEV_LOGIN === 'true';
                default:
                    return false;
            }
        },
        jwt({ token, user, account, profile }) {
            if (user) {
                if (account?.provider === ENTRA_PROVIDER) {
                    const oid = (profile as { oid?: string } | undefined)?.oid;
                    if (!oid) {
                        throw new Error('Microsoft 365 sign-in returned no object ID');
                    }
                    token.sub = oid;
                    token.idp = 'entra';
                } else if (account?.provider === TEAMS_SSO_PROVIDER) {
                    token.sub = user.id;
                    token.idp = 'entra';
                } else if (account?.provider === GOOGLE_PROVIDER) {
                    const sub = (profile as GoogleProfileClaims | undefined)?.sub;
                    if (typeof sub !== 'string' || !sub) {
                        throw new Error('Google sign-in returned no subject');
                    }
                    token.sub = sub;
                    token.idp = 'google';
                    // kept in the encrypted session cookie only; panel-api verifies it to link a first sign-in
                    token.googleIdToken = typeof account.id_token === 'string' ? account.id_token : undefined;
                } else {
                    // dev-login (non-production only): panel-api links it by the domain e-mail, the path
                    // its 'google' identity provider still takes
                    token.sub = profile?.sub ?? user.id ?? token.sub;
                    token.idp = 'google';
                }
                token.email = user.email ?? token.email;
                token.name = user.name ?? token.name;
            }
            return token;
        },
        session({ session, token }) {
            if (session.user && token.sub) {
                session.user.id = token.sub;
                session.user.idp = token.idp ?? 'google';
            }
            return session;
        },
    },
    pages: {
        signIn: '/login',
        signOut: '/'
    }
} satisfies NextAuthOptions;

export default authOptions;

export async function getPanelServerSession(): Promise<Session | null> {
    const s = await getServerSession(authOptions);

    // A session that predates the switch to Google (still valid for up to 12 hours) is not honoured: the sign-in
    // has to be repeated with the active identity provider.
    if (identity === 'google' && s?.user?.idp === 'entra') {
        return null;
    }

    if (s?.user?.idp === 'google') {
        // Server-side only: the session endpoint the browser reads never carries the ID token.
        const idToken = await googleIdTokenOfRequest();
        if (idToken) {
            s.user.googleIdToken = idToken;
        }
    }

    return s ?? null;
}

/** The still-fresh Google ID token stored in the session cookie of the current request, if any. */
async function googleIdTokenOfRequest(): Promise<string | undefined> {
    try {
        const jar = await requestCookies();
        const req = {
            headers: Object.fromEntries((await requestHeaders()).entries()),
            cookies: Object.fromEntries(jar.getAll().map(cookie => [cookie.name, cookie.value])),
        } as unknown as NextApiRequest;
        const token = await getToken({req, secret: process.env.NEXTAUTH_SECRET});
        return freshIdToken(token?.googleIdToken);
    } catch {
        return undefined;
    }
}

export async function isAuthenticated(): Promise<boolean> {
    const session = await getPanelServerSession();
    return !!session;
}
