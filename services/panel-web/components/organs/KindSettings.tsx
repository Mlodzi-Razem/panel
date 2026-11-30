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
import { updateKindAction } from "@/app/actions/organs";
import ActionForm from "@/components/form/ActionForm";
import { SelectField, TextField } from "@/components/form/Fields";
import { KindSummary } from "@/panel-api/organs/types";

/** Name for every kind; the "how many" setting only for kinds that do not follow from the statute. */
export default function KindSettings({kind}: { kind: KindSummary }) {
    const t = useTranslations('organs');
    const onlyOne = kind.scope === 'GLOBAL' ? 'ONE_NATIONAL' : 'ONE_PER_DISTRICT';

    return <ActionForm action={formData => updateKindAction(kind.id, formData)}
                       submitLabel={t('settings.save')}
                       successMessage={t('settings.saved')}
                       ariaLabel={t('settings.title')}>
        <TextField name="name" label={t('settings.name')} required maxLength={200} defaultValue={kind.name}/>
        {kind.statutory
            ? <p>{t('settings.cardinalityFixed', {value: t(`cardinalityLong.${kind.cardinality}`)})}</p>
            : <SelectField name="cardinality" label={t('settings.cardinality')} defaultValue={kind.cardinality}
                           hint={t('settings.cardinalityHint')}
                           options={[
                               {value: 'MANY', label: t('cardinalityLong.MANY')},
                               {value: onlyOne, label: t(`cardinalityLong.${onlyOne}`)},
                           ]}/>}
    </ActionForm>;
}
