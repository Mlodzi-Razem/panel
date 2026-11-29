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
import { publishAnnouncementAction } from "@/app/actions/start";
import ActionForm from "@/components/form/ActionForm";
import { SelectField, TextAreaField, TextField } from "@/components/form/Fields";
import styles from "./Start.module.scss";

export default function AnnouncementComposer({bodies}: { bodies: { id: number; name: string }[] }) {
    const t = useTranslations('start');
    return <details className={styles.composer}>
        <summary>{t('addAnnouncement')}</summary>
        <ActionForm action={publishAnnouncementAction} submitLabel={t('publish')} successMessage={t('published')}
                    resetOnSuccess ariaLabel={t('addAnnouncement')}>
            <SelectField name="bodyId" label={t('fieldBody')} required
                         defaultValue={bodies.length === 1 ? String(bodies[0].id) : undefined}
                         emptyLabel={bodies.length === 1 ? undefined : t('chooseBody')}
                         options={bodies.map(b => ({value: String(b.id), label: b.name}))}/>
            <TextField name="title" label={t('fieldTitle')} required maxLength={120}/>
            <TextAreaField name="content" label={t('fieldContent')} maxLength={2000}/>
            <TextField name="linkUrl" label={t('fieldLink')} type="url" maxLength={500} placeholder="https://"/>
            <TextField name="urgentUntil" label={t('fieldUrgentUntil')} type="date" hint={t('fieldUrgentHint')}/>
        </ActionForm>
    </details>;
}
