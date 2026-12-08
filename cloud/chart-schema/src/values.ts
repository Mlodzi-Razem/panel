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
    provider: z.enum(["graph", "gmail"]).optional(),
    sender: z.string(),
    dailyExternalLimit: z.number().int().min(0),
})

const PanelIdentity = z.object({
    provider: z.enum(["entra", "google"]),
});

const PanelGoogle = z.object({
    directory: z.object({
        enabled: z.boolean(),
        writeEnabled: z.boolean(),
    }),
    groupSync: z.object({
        enabled: z.boolean(),
        dryRun: z.boolean(),
        removalsEnabled: z.boolean(),
    }),
    workloadIdentity: z.object({
        enabled: z.boolean(),
        audience: z.string().regex(/^(\/\/iam\.googleapis\.com\/projects\/[0-9]+\/locations\/global\/workloadIdentityPools\/[a-z0-9-]+\/providers\/[a-z0-9-]+)?$/),
    }).optional(),
    profileSync: z.object({
        enabled: z.boolean(),
        dryRun: z.boolean(),
    }).optional(),
});

const HourMinute = z.string().regex(/^([01][0-9]|2[0-3]):[0-5][0-9]$/);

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
    summary: z.object({
        enabled: z.boolean(),
    }),
});

const PanelChatEvents = z.object({
    enabled: z.boolean(),
    audience: z.string(),
    mode: z.enum(["CLASSIC", "ADDON"]).default("CLASSIC"),
    endpointUrl: z.string().default(""),
})
    .refine(v => !v.enabled || v.audience.trim() !== "", {message: "panel.chatEvents.audience is required when enabled"})
    .refine(v => !(v.enabled && v.mode === "ADDON") || v.endpointUrl.trim() !== "", {message: "panel.chatEvents.endpointUrl is required when enabled in ADDON mode"});

const PanelMailbox = z.object({
    enabled: z.boolean(),
    push: z.object({
        enabled: z.boolean(),
        topic: z.string(),
        audience: z.string(),
        serviceAccount: z.string(),
    }),
})
    .refine(v => !v.push.enabled || v.enabled, {message: "panel.mailbox.push.enabled requires panel.mailbox.enabled"})
    .refine(v => !v.push.enabled || (v.push.topic.trim() !== "" && v.push.audience.trim() !== "" && v.push.serviceAccount.trim() !== ""), {message: "panel.mailbox.push.topic, audience and serviceAccount are required when push is enabled"});

const PanelCommunity = z.object({
    chatMode: z.enum(["disabled", "demo", "google"]),
});

const PanelChatClient = z.object({
    enabled: z.boolean(),
});

const PanelGoogleProvisioning = z.object({
    enabled: z.boolean(),
    dryRun: z.boolean().default(true),
    orgUnitPath: z.string().regex(/^\/[A-Za-z0-9 _\/.-]{0,255}$/).default("/"),
});

const PanelBelenios = z.object({
    enabled: z.boolean(),
    image: z.string(),
    imagePullSecret: z.string(),
    host: z.string(),
    storageClassName: z.string(),
    sizeGigabytes: z.number().int().min(1),
    tosUri: z.string(),
    admin: z.object({
        username: z.string().regex(/^[A-Za-z0-9._@+-]+$/),
        email: z.string(),
    }),
    server: z.object({
        mail: z.string(),
        returnPath: z.string(),
        name: z.string(),
        encodeRecipient: z.boolean(),
    }),
    replicaResources: z.object({
        maximumMemoryMb: z.number().int().min(256),
        requestedCpuCores: z.number().min(0.01),
    }),
    networkPolicy: z.object({
        enabled: z.boolean(),
    }),
    testGuards: z.object({
        configMap: z.string().regex(/^([a-z0-9]([-a-z0-9]*[a-z0-9])?)?$/),
    }).optional(),
}).refine(v => !v.enabled || (v.host.trim() !== "" && v.admin.email.trim() !== "" && v.server.mail.trim() !== ""), {
    message: "panel.belenios.host, panel.belenios.admin.email and panel.belenios.server.mail are required when enabled",
});

const PanelFees = z.object({
    bankAccount: z.string(),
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
    entra: z.object({
        tenantId: z.string(),
        clientId: z.string(),
        clientSecret: z.string(),
        clientCertificate: z.string(),
        clientCertificateKey: z.string(),
    }).optional(),
    belenios: z.object({
        adminPassword: z.string(),
        oidcClientId: z.string(),
        oidcClientSecret: z.string(),
    }).optional(),
    mailbox: z.object({
        tokenKey: z.string(),
    }).optional(),
    googleDirectory: z.object({
        serviceAccountEmail: z.string(),
        privateKey: z.string(),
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
        mailbox: PanelMailbox.optional(),
        community: PanelCommunity.optional(),
        chatClient: PanelChatClient.optional(),
        googleProvisioning: PanelGoogleProvisioning.optional(),
        fees: PanelFees.optional(),
        belenios: PanelBelenios.optional(),
        web: PanelWeb,
        gateway: Gateway,
        secrets: Secrets,
    }),
}).meta({id: "https://panel.mlodzirazem.org/chart/values"});

export default PanelValues;