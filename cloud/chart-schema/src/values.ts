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

import * as z from 'zod/v4';

const ServiceType = z.enum(['ClusterIP', 'LoadBalancer', 'NodePort']).meta({id: 'ServiceType'});
const K8SVersion = z.stringFormat("k8s-version", /v?\d+\.\d+\.\d+/).meta({id: 'K8SVersion'});
const Port = z.number().min(1).max(65535).meta({id: 'Port'});
const True = z.literal(true).meta({id: 'True'});
const False = z.literal(false).meta({id: 'False'});
const TargetResourcePercentage = z.number().min(0.001).max(100);

const PgVolume = z.object({
    cnpgPvcTemplate: z.object().or(z.string()),
    storageLimitGigabytes: z.number().int().min(1),
}).describe("Volume specification").meta({id: 'PgVolume'});

const ReplicaResources =
    (minMem: number = 2048, minCores: number = 2) => z.object({
                                                          maximumMemoryMb: z.number().int().min(minMem),
                                                          requestedCpuCores: z.number().min(minCores),
                                                      })
                                                      .describe(
                                                          "Resources requested for each replica. "
                                                          + "When there are multiple replicas, "
                                                          + "you need to multiply the "
                                                          + "requests by the number of replicas "
                                                          + "to calculate total resources usage.")
                                                      .meta({id: `ReplicaResources_${minMem}m_${minCores}c`});
const K8S = z.object({
    version: K8SVersion.optional()
                       .describe(
                           "Kubernetes version to assume when pulling 'alpine/kubectl'. "
                           + "Helm should be able to determine the proper version automatically, "
                           + "but your exact version tag may not be available in DockerHub",
                       ),
    prometheus: z.object({
        release: z.string().describe(
            "Helm release name for Prometheus Operator. "
            + "As kube-prometheus-stack is expected to be available in the cluster, "
            + "this setting is placed under the 'k8s' key.",
        ),
        podMonitors: z.object({
            enabled: z.boolean().describe(
                "Whether to render the PodMonitor resources. Requires the monitoring.coreos.com CRDs; "
                + "turn off on clusters without the prometheus operator.",
            ),
        }),
    }),
}).describe("Configuration specific to the running Kubernetes cluster.");
const Jaeger = z.discriminatedUnion('enabled', [
    z.looseObject({enabled: False.describe("OTEL collector will not be deployed and Jaeger will not be launched")}),
    z.object({
        enabled: True.describe("OTEL collector will be deployed and Jaeger will be launched"),
        image: z.string().describe("Jaeger image to use"),
        mode: z.enum(['deployment', 'daemonset', 'statefulset', 'sidecar']).describe("Jaeger Pod deployment mode"),
        gateway: z.discriminatedUnion('enabled', [
            z.looseObject({
                enabled: False.describe(
                    "No gateway will be deployed. To access Jaeger UI, you will have to manually forward service's ports"),
            }),
            z.object({
                enabled: True.describe("An API Gateway will be deployed to expose Jaeger UI on the specified port"),
                port: Port,
                gatewayClass: z.string().optional().describe("If empty, 'panel.gateway.gatewayClass' will be used"),
            }),
        ]),
    }),
]).describe("Jaeger and OpenTelemetry configuration");

const PgUser = z.object({
    username: z.string(),
    password: z.string(),
}).meta({id: 'PgUser'});

const Postgres = z.union([
    z.looseObject({
        jdbcUrl: z.url({protocol: /^jdbc:postgresql$/}),
    }).meta({id: 'ExternalPostgresConnection'}),
    z.looseObject({
        cnpg: z.object({
            install: z.boolean(),
            volumes: z.object({
                data: PgVolume,
                backup: PgVolume.optional(),
            }),
            resources: ReplicaResources(2048, 2),
            users: z.object({
                superuser: PgUser,
                mrpanel: PgUser,
            }),
        }),
    }).meta({id: 'CNPGClusterDescription'}),
]);

const HPA = z.union([
    z.looseObject({enabled: False}),
    z.object({
        enabled: True,
        minReplicas: z.number().int().min(1),
        maxReplicas: z.number().int().min(1),
        targetCpuPercentage: TargetResourcePercentage,
        targetMemoryPercentage: TargetResourcePercentage,
        behavior: z.object(),
    }),
]).describe("Horizontal Pod Autoscaler configuration").meta({id: 'HPA'});

const PanelApi = z.object({
    affinity: z.json(),
    replicaResources: ReplicaResources(1024, 1),
    image: z.string(),
    imagePullSecret: z.string().optional().describe(
        "Name of a pre-created docker-registry Secret (dockerconfigjson) for private images. "
        + "Unset = no imagePullSecrets are attached.",
    ),
    service: z.object({
        type: ServiceType,
    }),
    hpa: z.object({
        enabled: False,
    }),
    cache: z.object({
        externalized: False,
    }),
    config: z.union([z.json(), z.string()]),
    declarations: z.object({
        existingClaim: z.string().optional(),
        storageClassName: z.string().optional(),
        sizeGigabytes: z.number().int().min(1),
    }).describe("Persistent volume of the signed declarations and paper scans (personal data)."),
    networkPolicy: z.object({
        enabled: z.boolean(),
        monitoringNamespace: z.string(),
    }),
})

const PanelMail = z.object({
    enabled: z.boolean(),
    // Outbound channel: Microsoft Graph (the default) or the Gmail API (Google service account, gmail.send).
    provider: z.enum(["graph", "gmail"]).optional(),
    // Mailbox in the association's own domain; empty while mail is disabled.
    sender: z.string(),
    dailyExternalLimit: z.number().int().min(0),
})

// Which identity provider members sign in with. "entra" (the default) = Microsoft 365 and Teams; "google" = Google
// Workspace, which needs the OAuth client (panel.secrets.google.oauth) and panel.web.auth.google.workspaceDomain.
const PanelIdentity = z.object({
    provider: z.enum(["entra", "google"]),
});

// Google Workspace adapters of panel-api; both off by default. The service account's key lives only in the
// panel.secrets.googleDirectory secret; nothing here is secret.
const PanelGoogle = z.object({
    directory: z.object({
        enabled: z.boolean(),
        // Writes (user external ids, aliases, group members) need this on top of "enabled".
        writeEnabled: z.boolean(),
    }),
    groupSync: z.object({
        enabled: z.boolean(),
        // Report the differences between mandates and Google groups, change nothing.
        dryRun: z.boolean(),
        removalsEnabled: z.boolean(),
    }),
    // Keyless access for the service account (Workload Identity Federation): the pod gets a projected token with this
    // audience and exchanges it at Google STS; panel.secrets.googleDirectory.privateKey can then stay empty.
    workloadIdentity: z.object({
        enabled: z.boolean(),
        // //iam.googleapis.com/projects/<number>/locations/global/workloadIdentityPools/<pool>/providers/<provider>
        audience: z.string().regex(/^(\/\/iam\.googleapis\.com\/projects\/[0-9]+\/locations\/global\/workloadIdentityPools\/[a-z0-9-]+\/providers\/[a-z0-9-]+)?$/),
    }).optional(),
    // Mirror of the member's business card in Google (organizations.title, department, district building). Off by
    // default; dryRun logs the differences only. Writes also need directory.writeEnabled.
    profileSync: z.object({
        enabled: z.boolean(),
        dryRun: z.boolean(),
    }).optional(),
});

const HourMinute = z.string().regex(/^([01][0-9]|2[0-3]):[0-5][0-9]$/);

// Activity notifications (docs/adoc/google-workspace/notifications.adoc). The Panel bell is always on; Chat and
// e-mail are off until the Google side is configured. dryRun logs what would be sent and sends nothing.
const PanelNotifications = z.object({
    dryRun: z.boolean(),
    retentionDays: z.number().int().min(1),
    chat: z.object({
        enabled: z.boolean(),
        quietFrom: HourMinute,
        quietTo: HourMinute,
    }),
    mail: z.object({
        enabled: z.boolean(),
        digestAt: HourMinute,
    }),
    // The weekly fee summary of a district for the ZO.
    summary: z.object({
        enabled: z.boolean(),
    }),
});

// The HTTP endpoint of the Panel MR Chat app (POST /chat/events). When enabled the gateway routes exactly that path to
// panel-api and audience (the "Authentication audience" of the Chat app) is required.
const PanelChatEvents = z.object({
    enabled: z.boolean(),
    audience: z.string(),
}).refine(v => !v.enabled || v.audience.trim() !== "", {message: "panel.chatEvents.audience is required when enabled"});

const PanelFees = z.object({
    // The association's account shown to members; empty until it is filled in for the installation.
    bankAccount: z.string(),
    // Empty keeps the application defaults.
    recipientName: z.string(),
    titleTemplate: z.string(),
})

const PanelWeb = z.object({
    url: z.url(),
    metricsToken: z.string().optional(),
    auth: z.object({
        google: z.object({
            workspaceDomain: z.string(),
        }),
    }),
    affinity: z.json(),
    replicaResources: ReplicaResources(512, 0.5),
    image: z.string(),
    imagePullSecret: z.string().optional().describe(
        "Name of a pre-created docker-registry Secret (dockerconfigjson) for private images. "
        + "Unset = no imagePullSecrets are attached.",
    ),
    replicas: z.string().optional().describe(
        "Replica count used when hpa.enabled is false. Required in that case, and as a string "
        + "(the deployment template passes it through tpl).",
    ),
    service: z.object({
        type: ServiceType,
    }),
    hpa: HPA,
    rollingUpdates: z.union([
        z.looseObject({enabled: False}),
        z.object({
            maxUnavailable: z.number().int().min(1),
            maxSurge: z.number().int().min(1),
            enabled: True,
        }),
    ]),
});
const Gateway = z.discriminatedUnion('install', [
    z.looseObject({
        install: False,
    }),
    z.object({
        install: True,
        gatewayClass: z.string(),
        domains: z.string().array(),
        tls: z.object({
            issuer: z.enum(['origin-ca', 'letsencrypt']).describe(
                "Certificate issuer for panel-ssl-cert. 'origin-ca' keeps the Cloudflare Origin CA flow; "
                + "'letsencrypt' switches to a cert-manager ACME ClusterIssuer solved through an extra "
                + "HTTP:80 listener on the panel Gateway (cert-manager >= 1.16 with Gateway API support).",
            ),
            acmeEmail: z.string().describe(
                "ACME account e-mail for the letsencrypt issuer (required then; a public value).",
            ),
        }),
    }),
]);

const Secrets = z.object({
    postgres: z.object({
        database: z.string(),
        admin: z.object({
            username: z.string(),
            password: z.string(),
        }),
        panel: z.object({
            username: z.string(),
            password: z.string(),
        }),
    }),
    google: z.object({
        oauth: z.object({
            clientId: z.string(),
            clientSecret: z.string(),
        }),
        workspace: z.object({
            accountToken: z.string(),
        }),
    }),
    smtp: z.object({
        host: z.string(),
        port: Port,
        username: z.string(),
        password: z.string(),
    }),
    cloudflare: z.object({
        apiKey: z.string(),
    }),
    // The Panel MR app registration in Microsoft Entra. Empty values disable Microsoft 365 sign-in and the Teams app.
    entra: z.object({
        tenantId: z.string(),
        clientId: z.string(),
        clientSecret: z.string(),
        // PEM X.509 and PKCS#8; panel-api signs its Graph client credentials with the pair when present.
        clientCertificate: z.string(),
        clientCertificateKey: z.string(),
    }).optional(),
    // Service account with domain-wide delegation for the Google Directory adapter. Empty values disable it.
    googleDirectory: z.object({
        serviceAccountEmail: z.string(),
        // PKCS#8 PEM private key of the service account.
        privateKey: z.string(),
        // The administrator the service account acts as (a dedicated custom-role admin, not a super admin).
        delegatedAdmin: z.string(),
    }).optional(),
    panel: z.object({
        web: z.object({
            metricsToken: z.string(),
            nextauthToken: z.string().optional(),
        }),
        apiAuthSecret: z.string().min(32),
    })
});

const PanelValues = z.object({
    panel: z.object({
        k8s: K8S,
        jaeger: Jaeger,
        postgres: Postgres,
        api: PanelApi,
        mail: PanelMail.optional(),
        identity: PanelIdentity.optional(),
        google: PanelGoogle.optional(),
        notifications: PanelNotifications.optional(),
        chatEvents: PanelChatEvents.optional(),
        fees: PanelFees.optional(),
        web: PanelWeb,
        gateway: Gateway,
        secrets: Secrets,
    }),
}).meta({id: "https://panel.mlodzirazem.org/chart/values"});

export default PanelValues;