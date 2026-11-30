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

"use client";

import React, { useState, useTransition } from "react";
import { useTranslations } from "next-intl";
import { runSyncAction, syncReportAction } from "@/app/actions/bodyComposition";
import styles from "@/components/bodies/Bodies.module.scss";
import Button from "@/components/button/Button";
import { ErrorStatus } from "@/components/form/ActionForm";
import { FormattedDate } from "@/components/members/format";
import { Badge, Notice, Tone } from "@/components/page/Page";
import type { SyncReport, SyncResponse } from "@/panel-api/members/bodyCompositionTypes";
import type { ApiError } from "@/panel-api/members/types";

const TONES: Record<string, Tone> = {
    OK: 'success',
    PENDING: 'info',
    ERROR: 'danger',
    DISABLED: 'muted',
    DRY_RUN: 'warning',
    NO_GROUPS: 'muted',
};

/** The synchronisation of the organ with Google: state, the way it works now and the differences, in words. */
export default function SyncPanel({bodyId, initial}: { bodyId: number; initial: SyncResponse }) {
    const t = useTranslations('bodyComposition.sync');
    const [current, setCurrent] = useState(initial);
    const [report, setReport] = useState<SyncReport | null>(null);
    const [error, setError] = useState<ApiError | null>(null);
    const [done, setDone] = useState(false);
    const [pending, startTransition] = useTransition();
    const status = current.status;

    const check = () => {
        setError(null);
        setDone(false);
        startTransition(async () => {
            const outcome = await syncReportAction(bodyId);
            if (outcome.ok && outcome.data) {
                setReport(outcome.data);
            } else if (!outcome.ok) {
                setError(outcome.error);
            }
        });
    };

    const run = () => {
        setError(null);
        startTransition(async () => {
            const outcome = await runSyncAction(bodyId);
            if (outcome.ok && outcome.data) {
                setCurrent(outcome.data);
                setReport(null);
                setDone(true);
            } else if (!outcome.ok) {
                setError(outcome.error);
            }
        });
    };

    const errorText = (code: string) => t.has(`errorCodes.${code}` as 'errorCodes.GROUP_MISSING')
        ? t(`errorCodes.${code}` as 'errorCodes.GROUP_MISSING')
        : t('errorUnknown', {code});

    const line = (group: SyncReport['groups'][number]) => {
        if (group.missing) {
            return [t('report.missing', {group: group.group})];
        }
        if (!report?.compared) {
            return [group.toAdd.length === 0
                ? t('report.keepEmpty', {group: group.group})
                : t('report.keep', {group: group.group, count: group.toAdd.length, names: group.toAdd.join(', ')})];
        }
        const lines: string[] = [];
        if (group.toAdd.length > 0) {
            lines.push(t('report.add', {group: group.group, names: group.toAdd.join(', ')}));
        }
        if (group.toRemove.length > 0) {
            lines.push(t('report.remove', {group: group.group, count: group.toRemove.length, addresses: group.toRemove.join(', ')}));
        }
        return lines.length > 0 ? lines : [t('report.inSync', {group: group.group})];
    };

    return <div className={styles.resources}>
        <p>{t(`modes.${current.mode}` as 'modes.LIVE')}</p>
        <dl className={styles.syncFacts}>
            <div>
                <dt>{t('stateLabel')}</dt>
                <dd><Badge tone={TONES[status.state] ?? 'neutral'}>{t(`state.${status.state}` as 'state.OK')}</Badge></dd>
            </div>
            <div>
                <dt>{t('lastSuccess')}</dt>
                <dd>{status.lastSuccessAt ? <FormattedDate value={status.lastSuccessAt}/> : t('never')}</dd>
            </div>
            {status.lastAttemptAt && <div>
                <dt>{t('lastAttempt')}</dt>
                <dd><FormattedDate value={status.lastAttemptAt}/></dd>
            </div>}
            {status.nextAttemptAt && <div>
                <dt>{t('nextAttempt')}</dt>
                <dd><FormattedDate value={status.nextAttemptAt}/></dd>
            </div>}
            {status.attempts > 0 && <div>
                <dt>{t('attempts')}</dt>
                <dd>{status.attempts}</dd>
            </div>}
            {status.plannedChanges != null && <div>
                <dt>{t('planned')}</dt>
                <dd>{status.plannedChanges}</dd>
            </div>}
            {status.appliedChanges != null && <div>
                <dt>{t('applied')}</dt>
                <dd>{status.appliedChanges}</dd>
            </div>}
        </dl>
        {status.state === 'NO_GROUPS' && <Notice tone="muted">{t('noGroups')}</Notice>}
        {status.state === 'ERROR' && status.errorCode && <Notice tone="danger" role="alert">{errorText(status.errorCode)}</Notice>}
        <div>
            <Button variant="outline" disabled={pending} onClick={check}>{pending ? t('checking') : t('check')}</Button>
            {current.mode !== 'DISABLED' && <>
                {' '}
                <Button variant="primary" disabled={pending} onClick={run}>{t('run')}</Button>
            </>}
        </div>
        <div aria-live="polite">
            {error && <ErrorStatus error={error}/>}
            {done && <Notice tone="success" role="status">{t('runDone')}</Notice>}
            {report && <Notice tone="info" role="status">
                <p><strong>{t('checked')}</strong></p>
                <ul className={styles.reportList}>
                    {report.groups.flatMap(group => line(group).map(text => <li key={`${group.group}:${text}`}>{text}</li>))}
                </ul>
            </Notice>}
        </div>
    </div>;
}
