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
import { notFound } from "next/navigation";
import { getTranslations } from "next-intl/server";
import { forbidden } from "@/components/fees/guard";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import FunctionsPanel from "@/components/organs/FunctionsPanel";
import KindArchive from "@/components/organs/KindArchive";
import KindSettings from "@/components/organs/KindSettings";
import MatrixEditor from "@/components/organs/MatrixEditor";
import styles from "@/components/organs/Organs.module.scss";
import { Badge, Card, Notice, Page } from "@/components/page/Page";
import { hasPermission } from "@/panel-api/members/me";
import { requireMe } from "@/panel-api/members/requireMe";
import { PERMISSIONS } from "@/panel-api/members/types";
import { getKind, getMatrix, getPermissionCatalog } from "@/panel-api/organs/organs";

export default async function OrganKindPage({params}: { params: Promise<{ id: string }> }) {
    const me = await requireMe();
    if (!me) {
        return null;
    }
    const t = await getTranslations('organs');
    if (!hasPermission(me, PERMISSIONS.organsAdmin)) {
        return forbidden(t('title'));
    }

    const {id} = await params;
    if (!/^\d+$/.test(id)) {
        notFound();
    }
    const kindId = Number(id);
    const [kind, matrix, catalog] = await Promise.all([getKind(kindId), getMatrix(kindId), getPermissionCatalog()]);

    const back = {backHref: '/ustawienia/organy', backLabel: t('backToList')};
    if (!kind.ok) {
        if (kind.error.status === 404) {
            notFound();
        }
        return <Page title={t('title')} {...back}><ApiErrorNotice error={kind.error}/></Page>;
    }
    if (!matrix.ok || !catalog.ok) {
        const error = !matrix.ok ? matrix.error : !catalog.ok ? catalog.error : null;
        return <Page title={kind.data.summary.name} {...back}>{error && <ApiErrorNotice error={error}/>}</Page>;
    }

    const summary = kind.data.summary;

    return <Page title={summary.name}
                 subtitle={t(`cardinalityLong.${summary.cardinality}`)}
                 {...back}>
        <div className={styles.kindMeta}>
            {summary.statutory && <Badge tone="brand">{t('statutory')}</Badge>}
            {summary.archived && <Badge tone="muted">{t('archivedBadge')}</Badge>}
            <span className={styles.mutedText}>{t('organCount', {count: summary.organCount})}</span>
        </div>
        {summary.archived && <Notice tone="warning">{t('archivedNotice')}</Notice>}
        <Card title={t('settings.title')}>
            <KindSettings kind={summary}/>
        </Card>
        <Card title={t('functions.title')}>
            <FunctionsPanel kind={summary} functions={kind.data.functions}/>
        </Card>
        <Card title={t('matrixTitle')}>
            <MatrixEditor kind={summary} matrix={matrix.data} catalog={catalog.data}/>
        </Card>
        {!summary.statutory && <Card title={t('archive.title')}>
            <KindArchive kind={summary} blocker={kind.data.archiveBlocker ?? null}/>
        </Card>}
    </Page>;
}
