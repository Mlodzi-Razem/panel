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
import { createKindAction } from "@/app/actions/organs";
import ActionForm from "@/components/form/ActionForm";
import { SelectField, TextAreaField, TextField } from "@/components/form/Fields";
import styles from "@/components/organs/Organs.module.scss";
import { Cardinality, KindSummary } from "@/panel-api/organs/types";

type Level = 'GLOBAL' | 'LOCAL';

function Choice({name, value, checked, onChange, title, description}: {
    name: string;
    value: string;
    checked: boolean;
    onChange: () => void;
    title: string;
    description?: string;
}) {
    return <label className={styles.choice}>
        <input type="radio" name={name} value={value} checked={checked} onChange={onChange}/>
        <span>{title}{description && <small>{description}</small>}</span>
    </label>;
}

/** New organ kind in four plain steps: what it is called, how wide, how many, who sits in it. */
export default function NewKindWizard({kinds}: { kinds: KindSummary[] }) {
    const t = useTranslations('organs');
    const [level, setLevel] = useState<Level>('GLOBAL');
    const [cardinality, setCardinality] = useState<Cardinality>('MANY');

    const chooseLevel = (next: Level) => {
        setLevel(next);
        setCardinality('MANY');
    };
    const onlyOne: Cardinality = level === 'GLOBAL' ? 'ONE_NATIONAL' : 'ONE_PER_DISTRICT';

    return <ActionForm action={createKindAction} submitLabel={t('wizard.create')} ariaLabel={t('wizard.title')}>
        <ol className={styles.steps}>
            <li>
                <h2 className={styles.stepTitle}>{t('wizard.stepName')}</h2>
                <TextField name="name" label={t('wizard.name')} required maxLength={200} hint={t('wizard.nameHint')}/>
            </li>
            <li>
                <h2 className={styles.stepTitle}>{t('wizard.stepLevel')}</h2>
                <fieldset className={styles.choices}>
                    <legend className={styles.srOnly}>{t('wizard.stepLevel')}</legend>
                    <Choice name="scope" value="GLOBAL" checked={level === 'GLOBAL'} onChange={() => chooseLevel('GLOBAL')}
                            title={t('wizard.levelNational')} description={t('wizard.levelNationalHint')}/>
                    <Choice name="scope" value="LOCAL" checked={level === 'LOCAL'} onChange={() => chooseLevel('LOCAL')}
                            title={t('wizard.levelDistrict')} description={t('wizard.levelDistrictHint')}/>
                </fieldset>
            </li>
            <li>
                <h2 className={styles.stepTitle}>{t('wizard.stepCount')}</h2>
                <fieldset className={styles.choices}>
                    <legend className={styles.srOnly}>{t('wizard.stepCount')}</legend>
                    <Choice name="cardinality" value="MANY" checked={cardinality === 'MANY'}
                            onChange={() => setCardinality('MANY')}
                            title={t('cardinalityLong.MANY')} description={t('wizard.manyHint')}/>
                    <Choice name="cardinality" value={onlyOne} checked={cardinality === onlyOne}
                            onChange={() => setCardinality(onlyOne)}
                            title={t(`cardinalityLong.${onlyOne}`)} description={t('wizard.oneHint')}/>
                </fieldset>
            </li>
            <li>
                <h2 className={styles.stepTitle}>{t('wizard.stepFunctions')}</h2>
                <TextAreaField name="functions" label={t('wizard.functions')} required maxLength={2000}
                               hint={t('wizard.functionsHint')}/>
                <SelectField name="copyPermissionsFromKindId"
                             label={t('wizard.copyFrom')}
                             emptyLabel={t('wizard.copyNone')}
                             hint={level === 'GLOBAL' ? t('wizard.copyHintNational') : t('wizard.copyHint')}
                             options={kinds.filter(k => !k.archived).map(k => ({value: String(k.id), label: k.name}))}/>
            </li>
        </ol>
    </ActionForm>;
}
