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
import { createBodyAction } from "@/app/actions/bodies";
import ActionForm from "@/components/form/ActionForm";
import { SelectField, TextField } from "@/components/form/Fields";
import { Body, BodyTemplate } from "@/panel-api/members/types";

export default function CreateBodyForm({templates, bodies}: { templates: BodyTemplate[]; bodies: Body[] }) {
    const t = useTranslations('bodies');
    const tEnums = useTranslations('enums');
    const [templateId, setTemplateId] = useState('');

    const template = templates.find(x => String(x.id) === templateId);
    const parentTemplateId = template?.parentTemplateId ?? null;
    // what can be created is the server's answer, from the same rule that refuses a creation
    const parentCandidates = parentTemplateId === null ? [] : bodies.filter(b => b.templateId === parentTemplateId);
    const parents = parentCandidates.filter(b => !template?.unavailableParentIds.includes(b.id));
    const taken = parentCandidates.filter(b => template?.unavailableParentIds.includes(b.id));

    return <ActionForm action={createBodyAction} submitLabel={t('createBody')} ariaLabel={t('createTitle')}>
        <SelectField name="templateId"
                     label={t('template')}
                     required
                     emptyLabel={t('chooseTemplate')}
                     onChange={setTemplateId}
                     hint={t('createUnavailableHint')}
                     options={templates.filter(x => !x.archived).map(x => {
                         const label = `${x.name} (${tEnums.has(`bodyKind.${x.kind}`) ? tEnums(`bodyKind.${x.kind}`) : x.kind})`;
                         const reason = x.unavailableReason && !x.creatable && t.has(`unavailable.${x.unavailableReason}`)
                             ? t(`unavailable.${x.unavailableReason}`) : null;
                         return {
                             value: String(x.id),
                             label: reason ? `${label} - ${reason}` : label,
                             disabled: !x.creatable,
                         };
                     })}/>
        {parentTemplateId !== null && <SelectField name="parentBodyId"
                                                   label={t('parent')}
                                                   required
                                                   emptyLabel={t('chooseParent')}
                                                   hint={taken.length > 0
                                                       ? t('parentTakenHint', {names: taken.map(p => p.name).join(', ')})
                                                       : undefined}
                                                   options={parents.map(p => ({value: String(p.id), label: p.name}))}/>}
        <TextField name="name" label={t('name')} required maxLength={200}/>
        <TextField name="email" label={t('email')} type="email" maxLength={200}/>
        <TextField name="code" label={t('code')} maxLength={50} hint={t('codeHint')}/>
    </ActionForm>;
}
