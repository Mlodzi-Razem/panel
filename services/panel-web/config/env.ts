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

const REQUIRED_ENV_VARS = {
    PANEL_APP_NAME: 'The display name of the application',
    PANEL_METRICS_AUTH_TOKEN: 'The authentication token for metrics collection',
    PANEL_API_URL: 'The URL of the panel-api component',
    PANEL_API_AUTH_SECRET: 'The shared secret (at least 32 bytes) used to sign service tokens sent to panel-api',
    NEXTAUTH_SECRET: 'The secret used for NextAuth.js',
    NEXTAUTH_URL: 'The URL of the server',
} as const;
export type PanelEnvKeyName = keyof typeof REQUIRED_ENV_VARS;
export const REQUIRED_ENV_VARS_NAMES = Object.keys(REQUIRED_ENV_VARS) as ReadonlyArray<PanelEnvKeyName>;

const IS_NEXT_BUILD_PHASE = process.env.NEXT_PHASE === 'phase-production-build';
const BUILD_PHASE_PLACEHOLDER = '__panel_build_phase_placeholder__';

const PanelEnv: Record<PanelEnvKeyName, string> = REQUIRED_ENV_VARS_NAMES
    .map(envVarName => {
        const envValue = process.env[envVarName] || (IS_NEXT_BUILD_PHASE ? BUILD_PHASE_PLACEHOLDER : undefined);

        if (!envValue) {
            const purpose = REQUIRED_ENV_VARS[envVarName];
            throw new Error(`Required environment variable ${envVarName} is not set. Its purpose: ${purpose}`);
        }

        return [envVarName, envValue] as const;
    })
    .reduce(
        (acc, [key, value]) => ({
            ...acc,
            [key]: value,
        } as const),
        {},
    ) as Record<PanelEnvKeyName, string>;

export default PanelEnv;

const OPTIONAL_ENV_VARS = {
    PANEL_IDENTITY_PROVIDER: 'The identity provider members sign in with: "google" (the default, Google Workspace) or "entra" (Microsoft 365 and Teams)',
    PANEL_GOOGLE_CLIENT_ID: 'The OAuth client ID of the Panel web client in Google Cloud; with the secret, enables Google sign-in when PANEL_IDENTITY_PROVIDER=google',
    PANEL_GOOGLE_CLIENT_SECRET: 'The OAuth client secret of PANEL_GOOGLE_CLIENT_ID',
    PANEL_MAILBOX_ENABLED: 'Set to "true" to ask Google sign-in for the Gmail and Chat scopes and enable the mailbox',
    PANEL_GOOGLE_WORKSPACE_DOMAIN: 'The Google Workspace primary domain whose accounts may sign in (the hd claim); defaults to mlodzirazem.org',
    PANEL_ENTRA_TENANT_ID: 'The Microsoft Entra tenant ID; enables Microsoft 365 sign-in and the Teams app',
    PANEL_ENTRA_CLIENT_ID: 'The client ID of the Panel MR app registration in Microsoft Entra',
    PANEL_ENTRA_CLIENT_SECRET: 'The client secret of the Panel MR app registration; one way to enable sign-in in the browser',
    PANEL_ENTRA_CLIENT_CERTIFICATE: 'The PEM certificate of the Panel MR app registration; with its key, enables sign-in in the browser without a client secret',
    PANEL_ENTRA_CLIENT_CERTIFICATE_KEY: 'The PKCS#8 PEM private key of PANEL_ENTRA_CLIENT_CERTIFICATE',
} as const;
export type PanelOptionalEnvKeyName = keyof typeof OPTIONAL_ENV_VARS;

function optional(name: PanelOptionalEnvKeyName): string | undefined {
    const value = process.env[name]?.trim();
    return value ? value : undefined;
}

export type EntraConfig = {
    tenantId: string;
    clientId: string;
    clientSecret?: string;
    clientCertificate?: { certificate: string; key: string };
};

function pem(name: PanelOptionalEnvKeyName): string | undefined {
    return optional(name)?.replace(/\\n/g, '\n');
}

export function entraConfig(): EntraConfig | undefined {
    const tenantId = optional('PANEL_ENTRA_TENANT_ID');
    const clientId = optional('PANEL_ENTRA_CLIENT_ID');

    if (!tenantId || !clientId) {
        return undefined;
    }

    const certificate = pem('PANEL_ENTRA_CLIENT_CERTIFICATE');
    const key = pem('PANEL_ENTRA_CLIENT_CERTIFICATE_KEY');

    return {
        tenantId,
        clientId,
        clientSecret: optional('PANEL_ENTRA_CLIENT_SECRET'),
        clientCertificate: certificate && key ? {certificate, key} : undefined,
    };
}

export type IdentityProviderKind = 'entra' | 'google';

export function identityProvider(): IdentityProviderKind {
    const value = optional('PANEL_IDENTITY_PROVIDER')?.toLowerCase();

    if (value === undefined || value === 'google') {
        return 'google';
    }
    if (value === 'entra') {
        return 'entra';
    }
    throw new Error('PANEL_IDENTITY_PROVIDER must be "entra" or "google"');
}

export function mailboxEnabled(): boolean {
    return optional('PANEL_MAILBOX_ENABLED')?.toLowerCase() === 'true';
}

export type GoogleConfig = {
    clientId: string;
    clientSecret: string;
    workspaceDomain: string;
};

export function googleConfig(): GoogleConfig | undefined {
    const clientId = optional('PANEL_GOOGLE_CLIENT_ID');
    const clientSecret = optional('PANEL_GOOGLE_CLIENT_SECRET');

    if (!clientId || !clientSecret) {
        return undefined;
    }

    return {
        clientId,
        clientSecret,
        workspaceDomain: (optional('PANEL_GOOGLE_WORKSPACE_DOMAIN') ?? 'mlodzirazem.org').toLowerCase(),
    };
}

const TRUSTED_PROXY_HOPS_ENV_VAR = 'PANEL_TRUSTED_PROXY_HOPS';

export function trustedProxyHops(): number {
    const hops = Number(process.env[TRUSTED_PROXY_HOPS_ENV_VAR]?.trim() || '0');
    return Number.isInteger(hops) && hops > 0 ? hops : 0;
}

const RECRUITMENT_DECLARATION_MOCK_ENV_VAR = 'PANEL_RECRUITMENT_DECLARATION_MOCK';

export function recruitmentDeclarationMockEnabled(): boolean {
    return process.env[RECRUITMENT_DECLARATION_MOCK_ENV_VAR]?.trim() === '1';
}

