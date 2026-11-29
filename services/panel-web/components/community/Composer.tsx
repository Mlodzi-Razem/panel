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

import React, { useState } from "react";
import { useTranslations } from "next-intl";
import { createThreadAction } from "@/app/actions/community";
import ActionForm from "@/components/form/ActionForm";
import { TextAreaField, TextField } from "@/components/form/Fields";
import { COMPOSABLE_KINDS } from "@/panel-api/community/community-constants";
import styles from "./Kawiarnia.module.scss";

export default function Composer() {
    const t = useTranslations('kawiarnia');
    const [kind, setKind] = useState<string>('DISCUSSION');
    return <ActionForm action={createThreadAction} submitLabel={t('post')} successMessage={t('posted')}
                       resetOnSuccess ariaLabel={t('composerTitle')}
                       onSuccess={() => setKind('DISCUSSION')}>
        <fieldset className={styles.kinds}>
            <legend>{t('composerTitle')}</legend>
            {COMPOSABLE_KINDS.map(k => <label key={k}>
                <input type="radio" name="kind" value={k} checked={kind === k} onChange={() => setKind(k)}/>
                {t(`kind.${k}`)}
            </label>)}
        </fieldset>
        <TextField name="topic" label={t('topic')} hint={t('topicHint')} maxLength={41}/>
        <TextAreaField name="text" label={t(`textLabel.${kind}`)} required maxLength={3000}/>
        {kind === 'POLL' && <>
            <TextField name="options" label={t('option', {n: 1})} required maxLength={100}/>
            <TextField name="options" label={t('option', {n: 2})} required maxLength={100}/>
            <TextField name="options" label={t('option', {n: 3})} maxLength={100}/>
            <TextField name="options" label={t('option', {n: 4})} maxLength={100}/>
        </>}
    </ActionForm>;
}
