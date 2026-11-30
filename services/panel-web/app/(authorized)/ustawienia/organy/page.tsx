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

import React from "react";
import Link from "next/link";
import { getTranslations } from "next-intl/server";
import { forbidden } from "@/components/fees/guard";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import styles from "@/components/organs/Organs.module.scss";
import { Badge, Card, LinkButton, Page } from "@/components/page/Page";
import { hasPermission } from "@/panel-api/members/me";
import { requireMe } from "@/panel-api/members/requireMe";
import { PERMISSIONS } from "@/panel-api/members/types";
import { listKinds } from "@/panel-api/organs/organs";
import type { KindSummary } from "@/panel-api/organs/types";

type Labels = {
    statutory: string;
    archived: string;
    cardinality: (kind: KindSummary) => string;
    organs: (kind: KindSummary) => string;
    functions: (kind: KindSummary) => string;
};

function KindCard({kind, labels}: { kind: KindSummary; labels: Labels }) {
    return <Link href={`/ustawienia/organy/${kind.id}`} className={styles.kindCard}>
        <h3>{kind.name}</h3>
        <span className={styles.kindMeta}>
            {kind.statutory && <Badge tone="brand">{labels.statutory}</Badge>}
            {kind.archived && <Badge tone="muted">{labels.archived}</Badge>}
        </span>
        <span className={styles.kindFacts}>
            <span>{labels.cardinality(kind)}</span>
        </span>
        <span className={styles.kindFacts}>
            <span>{labels.organs(kind)}</span>
            <span>{labels.functions(kind)}</span>
        </span>
    </Link>;
}

export default async function OrganKindsPage() {
    const me = await requireMe();
    if (!me) {
        return null;
    }
    const t = await getTranslations('organs');
    if (!hasPermission(me, PERMISSIONS.organsAdmin)) {
        return forbidden(t('title'));
    }

    const result = await listKinds();
    const actions = <LinkButton href="/ustawienia/organy/nowy" primary>{t('newKind')}</LinkButton>;
    if (!result.ok) {
        return <Page title={t('title')} subtitle={t('subtitle')}><ApiErrorNotice error={result.error}/></Page>;
    }

    const labels: Labels = {
        statutory: t('statutory'),
        archived: t('archivedBadge'),
        cardinality: k => t(`cardinalityLong.${k.cardinality}`),
        organs: k => t('organCount', {count: k.organCount}),
        functions: k => t('functionCount', {count: k.functionCount}),
    };
    const active = result.data.filter(k => !k.archived);
    const national = active.filter(k => k.scope === 'GLOBAL');
    const district = active.filter(k => k.scope === 'LOCAL');
    const archived = result.data.filter(k => k.archived);

    return <Page title={t('title')} subtitle={t('subtitle')} actions={actions}>
        <Card title={t('nationalKinds')} hint={t('nationalKindsHint')}>
            <div className={styles.kindGrid}>{national.map(k => <KindCard key={k.id} kind={k} labels={labels}/>)}</div>
        </Card>
        <Card title={t('districtKinds')} hint={t('districtKindsHint')}>
            <div className={styles.kindGrid}>{district.map(k => <KindCard key={k.id} kind={k} labels={labels}/>)}</div>
        </Card>
        {archived.length > 0 && <Card title={t('archivedKinds')}>
            <div className={styles.kindGrid}>{archived.map(k => <KindCard key={k.id} kind={k} labels={labels}/>)}</div>
        </Card>}
    </Page>;
}
