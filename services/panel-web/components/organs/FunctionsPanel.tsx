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

import React from "react";
import { useTranslations } from "next-intl";
import { addFunctionAction, renameFunctionAction, setFunctionArchivedAction } from "@/app/actions/organs";
import ActionButton from "@/components/form/ActionButton";
import ActionForm from "@/components/form/ActionForm";
import { TextField } from "@/components/form/Fields";
import { Badge, Notice } from "@/components/page/Page";
import styles from "@/components/organs/Organs.module.scss";
import { KindSummary } from "@/panel-api/organs/types";
import type { FunctionView } from "@/panel-api/organs/types";

function FunctionRow({f, statutory}: { f: FunctionView; statutory: boolean }) {
    const t = useTranslations('organs');
    return <li className={styles.functionRow} data-archived={f.archived}>
        <div className={styles.functionName}>
            <strong>{f.name}</strong>
            <span className={styles.mutedText}>{t('functions.holders', {count: f.currentHolders})}</span>
        </div>
        <div className={styles.buttons}>
            {f.archived && <Badge tone="muted">{t('functions.archived')}</Badge>}
            <details>
                <summary>{t('functions.rename')}</summary>
                <ActionForm action={formData => renameFunctionAction(f.id, formData)}
                            submitLabel={t('functions.saveName')}
                            ariaLabel={t('functions.renameFor', {name: f.name})}>
                    <TextField name="name" label={t('functions.name')} required maxLength={200} defaultValue={f.name}/>
                </ActionForm>
            </details>
            {!statutory && (f.archived
                ? <ActionButton action={() => setFunctionArchivedAction(f.id, false)}
                                label={t('functions.restore')} ariaLabel={t('functions.restoreFor', {name: f.name})}/>
                : <ActionButton action={() => setFunctionArchivedAction(f.id, true)}
                                label={t('functions.archive')} variant="outline"
                                confirmMessage={t('functions.archiveConfirm', {name: f.name})}
                                ariaLabel={t('functions.archiveFor', {name: f.name})}/>)}
        </div>
    </li>;
}

export default function FunctionsPanel({kind, functions}: { kind: KindSummary; functions: FunctionView[] }) {
    const t = useTranslations('organs');

    return <div className={styles.stack}>
        {kind.statutory && <Notice tone="info">{t('functions.statutoryNotice')}</Notice>}
        <ul className={styles.functionList}>
            {functions.map(f => <FunctionRow key={f.id} f={f} statutory={kind.statutory}/>)}
        </ul>
        {!kind.statutory && <ActionForm action={formData => addFunctionAction(kind.id, formData)}
                                        submitLabel={t('functions.add')}
                                        resetOnSuccess
                                        ariaLabel={t('functions.addTitle')}>
            <TextField name="name" label={t('functions.newName')} required maxLength={200}/>
        </ActionForm>}
    </div>;
}
