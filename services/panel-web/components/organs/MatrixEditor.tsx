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

import React, { useMemo, useState, useTransition } from "react";
import { useLocale, useTranslations } from "next-intl";
import { saveMatrixAction } from "@/app/actions/organs";
import Button from "@/components/button/Button";
import { ErrorStatus } from "@/components/form/ActionForm";
import { Badge } from "@/components/page/Page";
import styles from "@/components/organs/Organs.module.scss";
import { ActionResult, ApiError } from "@/panel-api/members/types";
import {
    Catalog,
    CellChange,
    cellKey,
    FunctionView,
    KindSummary,
    Matrix,
    MatrixPreview,
    Scope,
    scopesFor,
} from "@/panel-api/organs/types";

type Value = Scope | '';

export default function MatrixEditor({kind, matrix, catalog}: {
    kind: KindSummary;
    matrix: Matrix;
    catalog: Catalog;
}) {
    const t = useTranslations('organs');
    const locale = useLocale() === 'pl' ? 'pl' : 'en';
    const [pending, startTransition] = useTransition();

    const functions: FunctionView[] = matrix.functions.filter(f => !f.archived);
    const original = useMemo(() => {
        const values: Record<string, Value> = {};
        for (const cell of matrix.cells) {
            values[cellKey(cell.functionId, cell.permission)] = cell.scope;
        }
        return values;
    }, [matrix]);

    const [values, setValues] = useState<Record<string, Value>>(original);
    const [preview, setPreview] = useState<MatrixPreview | null>(null);
    const [error, setError] = useState<ApiError | null>(null);
    const [saved, setSaved] = useState(false);

    const valueOf = (functionId: number, permission: string): Value => values[cellKey(functionId, permission)] ?? '';
    const originalOf = (functionId: number, permission: string): Value => original[cellKey(functionId, permission)] ?? '';

    const changes: CellChange[] = [];
    for (const f of functions) {
        for (const p of catalog.permissions) {
            const now = valueOf(f.id, p.code);
            if (now !== originalOf(f.id, p.code)) {
                changes.push({functionId: f.id, permission: p.code, scope: now === '' ? null : now});
            }
        }
    }

    const scopeLabel = (scope: Scope | '' | null | undefined) => scope ? t(`scope.${scope}`) : t('scope.NONE');
    const permissionName = (code: string) => {
        const p = catalog.permissions.find(x => x.code === code);
        return p ? p.name[locale] : code;
    };
    const functionName = (id: number) => functions.find(f => f.id === id)?.name ?? String(id);

    const edit = (functionId: number, permission: string, value: Value) => {
        setValues(prev => ({...prev, [cellKey(functionId, permission)]: value}));
        setPreview(null);
        setError(null);
        setSaved(false);
    };

    const run = (dryRun: boolean) => {
        startTransition(async () => {
            const outcome: ActionResult<MatrixPreview> = await saveMatrixAction(kind.id, changes, dryRun);
            if (!outcome.ok) {
                setError(outcome.error);
                setPreview(null);
                return;
            }
            setError(null);
            if (dryRun) {
                setPreview(outcome.data ?? null);
            } else {
                setPreview(null);
                setSaved(true);
            }
        });
    };

    const reset = () => {
        setValues(original);
        setPreview(null);
        setError(null);
    };

    if (functions.length === 0) {
        return <p>{t('matrixNoFunctions')}</p>;
    }

    return <div className={styles.stack}>
        <p className={styles.mutedText}>{t('matrixIntro')}</p>
        <div className={styles.matrixWrap} role="region" aria-label={t('matrixRegion')} tabIndex={0}>
            <table className={styles.matrix}>
                <caption className={styles.srOnly}>{t('matrixCaption', {name: kind.name})}</caption>
                <thead>
                <tr>
                    <th scope="col">{t('matrixPermission')}</th>
                    {functions.map(f => <th scope="col" key={f.id}>{f.name}</th>)}
                </tr>
                </thead>
                <tbody>
                {catalog.groups.map(group => {
                    const perms = catalog.permissions.filter(p => p.group === group.code);
                    if (perms.length === 0) {
                        return null;
                    }
                    return <React.Fragment key={group.code}>
                        <tr className={styles.groupRow}>
                            <th scope="colgroup" colSpan={functions.length + 1}>{group.name[locale]}</th>
                        </tr>
                        {perms.map(p => {
                            const options = scopesFor(p.scopes, kind.scope);
                            return <tr key={p.code}>
                                <th scope="row">
                                    <span className={styles.permName}>
                                        {p.name[locale]}
                                        {p.sensitive && <span className={styles.sensitive}>
                                            <Badge tone="warning">{t('sensitive')}</Badge>
                                        </span>}
                                    </span>
                                    <span className={styles.permDescription}>{p.description[locale]}</span>
                                    <span className={styles.permShort}>{p.short}</span>
                                </th>
                                {functions.map(f => {
                                    const value = valueOf(f.id, p.code);
                                    const changed = value !== originalOf(f.id, p.code);
                                    // a value the API already holds stays selectable even if no longer offered
                                    const offered = value !== '' && !options.includes(value) ? [...options, value] : options;
                                    return <td key={f.id}>
                                        <select className={styles.cellSelect}
                                                value={value}
                                                data-changed={changed}
                                                data-empty={value === ''}
                                                disabled={pending}
                                                aria-label={t('cellLabel', {permission: p.name[locale], function: f.name})}
                                                onChange={e => edit(f.id, p.code, e.target.value as Value)}>
                                            <option value="">{t('scope.NONE')}</option>
                                            {offered.map(s => <option key={s} value={s}>{t(`scope.${s}`)}</option>)}
                                        </select>
                                    </td>;
                                })}
                            </tr>;
                        })}
                    </React.Fragment>;
                })}
                </tbody>
            </table>
        </div>

        <div aria-live="polite" className={styles.stack}>
            {error && <ErrorStatus error={error}/>}
            {saved && changes.length === 0 && <p role="status" className={styles.successText}>{t('matrixSaved')}</p>}
            {preview && <div className={styles.preview} role="status">
                {preview.changes.length === 0
                    ? <p>{t('previewNothing')}</p>
                    : <>
                        <p><strong>{t('previewSummary', {cells: preview.changes.length, people: preview.affectedMembers})}</strong></p>
                        <ul>
                            {preview.changes.map(c => <li key={cellKey(c.functionId, c.permission)}>
                                {t('previewChange', {
                                    permission: permissionName(c.permission),
                                    function: functionName(c.functionId),
                                    from: scopeLabel(c.from),
                                    to: scopeLabel(c.to),
                                })}
                            </li>)}
                        </ul>
                        <p>{t('previewConfirm')}</p>
                    </>}
            </div>}
        </div>

        <div className={styles.buttons}>
            {preview && preview.changes.length > 0
                ? <>
                    <Button variant="primary" onClick={() => run(false)} disabled={pending}>{t('saveChanges')}</Button>
                    <Button variant="outline" onClick={() => setPreview(null)} disabled={pending}>{t('backToEditing')}</Button>
                </>
                : <Button variant="primary" onClick={() => run(true)} disabled={pending || changes.length === 0}>
                    {t('checkChanges', {count: changes.length})}
                </Button>}
            <Button variant="ghost" onClick={reset} disabled={pending || changes.length === 0}>{t('discardChanges')}</Button>
        </div>
    </div>;
}
