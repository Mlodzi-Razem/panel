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

import React, { useId, useState } from "react";
import { useTranslations } from "next-intl";
import Button from "@/components/button/Button";
import styles from "@/components/cockpit/Cockpit.module.scss";
import { newTileId } from "@/components/cockpit/layout";
import Dialog from "@/components/dialog/Dialog";
import formStyles from "@/components/form/Form.module.scss";
import type { Catalog, ParamSpec, Tile, WidgetSpec } from "@/panel-api/finance/types";

export type DistrictOption = { id: number; name: string };

/** Which optional parameters make sense for the chosen widget and its main choice. */
function relevant(spec: WidgetSpec, param: ParamSpec, values: Record<string, string>): boolean {
    if (spec.type === 'stat' && param.name === 'districtId') {
        return values.metric === 'COLLECTION_RATE' || values.metric === 'ARREARS_AMOUNT';
    }
    if (spec.type === 'table' && param.name === 'source') {
        return values.dataset === 'DOCUMENTS';
    }
    return true;
}

export default function AddTileDialog({open, onClose, catalog, districts, onAdd}: {
    open: boolean;
    onClose: () => void;
    catalog: Catalog;
    districts: DistrictOption[];
    onAdd: (tile: Omit<Tile, 'x' | 'y'>) => void;
}) {
    const t = useTranslations('cockpit');
    const id = useId();
    const [widget, setWidget] = useState<string>(catalog.widgets[0]?.type ?? 'stat');
    const [values, setValues] = useState<Record<string, string>>({});
    const [categories, setCategories] = useState<number[]>([]);
    const [title, setTitle] = useState('');
    const spec = catalog.widgets.find(w => w.type === widget) ?? catalog.widgets[0];

    if (!spec) {
        return null;
    }

    const label = (path: string, fallback: string) => t.has(path) ? t(path) : fallback;
    const valueOf = (param: ParamSpec) => values[param.name] ?? (param.required ? (param.values[0] ?? '') : '');

    const reset = (next: string) => {
        setWidget(next);
        setValues({});
        setCategories([]);
    };

    const submit = (event: React.FormEvent) => {
        event.preventDefault();
        const params: Record<string, string> = {};
        for (const param of spec.params) {
            if (!relevant(spec, param, {...values, ...Object.fromEntries(spec.params
                .filter(p => p.required).map(p => [p.name, valueOf(p)]))})) {
                continue;
            }
            const raw = param.type === 'IDS' ? categories.join(',') : valueOf(param);
            if (raw !== '') {
                params[param.name] = raw;
            }
        }
        onAdd({
            id: newTileId(), widget: spec.type, title: title.trim() || null, params,
            w: spec.defaultWidth, h: spec.defaultHeight,
        });
        setTitle('');
        reset(widget);
        onClose();
    };

    const shown = {...values, ...Object.fromEntries(spec.params.filter(p => p.required).map(p => [p.name, valueOf(p)]))};

    return <Dialog open={open} title={t('addTile')} onClose={onClose}>
        <form onSubmit={submit} className={formStyles.form} aria-label={t('addTile')}>
            <div className={formStyles.field}>
                <label className={formStyles.label} htmlFor={`${id}-widget`}>{t('widget')}</label>
                <select id={`${id}-widget`} className={formStyles.input} value={widget}
                        onChange={e => reset(e.target.value)}>
                    {catalog.widgets.map(w => <option key={w.type} value={w.type}>
                        {label(`widgetNames.${w.type}`, w.type)}
                    </option>)}
                </select>
                <span className={formStyles.hint}>{label(`widgetHints.${spec.type}`, '')}</span>
            </div>
            <div className={formStyles.field}>
                <label className={formStyles.label} htmlFor={`${id}-title`}>{t('tileTitle')}</label>
                <input id={`${id}-title`} className={formStyles.input} value={title} maxLength={catalog.maxTitleLength}
                       onChange={e => setTitle(e.target.value)}/>
                <span className={formStyles.hint}>{t('tileTitleHint')}</span>
            </div>
            {spec.params.filter(p => relevant(spec, p, shown)).map(param => {
                const fieldId = `${id}-${param.name}`;
                const name = label(`params.${param.name}`, param.name);
                if (param.type === 'ENUM') {
                    return <div className={formStyles.field} key={param.name}>
                        <label className={formStyles.label} htmlFor={fieldId}>{name}</label>
                        <select id={fieldId} className={formStyles.input} value={valueOf(param)}
                                required={param.required}
                                onChange={e => setValues({...values, [param.name]: e.target.value})}>
                            {!param.required && <option value="">{param.defaultValue
                                ? t('defaultValue', {value: label(`values.${param.name}.${param.defaultValue}`, param.defaultValue)})
                                : t('any')}</option>}
                            {param.values.map(v => <option key={v} value={v}>
                                {label(`values.${param.name}.${v}`, v)}
                            </option>)}
                        </select>
                    </div>;
                }
                if (param.type === 'INT') {
                    return <div className={formStyles.field} key={param.name}>
                        <label className={formStyles.label} htmlFor={fieldId}>{name}</label>
                        <input id={fieldId} className={formStyles.input} type="number" inputMode="numeric"
                               min={param.min ?? undefined} max={param.max ?? undefined}
                               placeholder={param.defaultValue ?? undefined} value={valueOf(param)}
                               onChange={e => setValues({...values, [param.name]: e.target.value})}/>
                    </div>;
                }
                if (param.type === 'ID') {
                    return <div className={formStyles.field} key={param.name}>
                        <label className={formStyles.label} htmlFor={fieldId}>{name}</label>
                        <select id={fieldId} className={formStyles.input} value={valueOf(param)}
                                onChange={e => setValues({...values, [param.name]: e.target.value})}>
                            <option value="">{t('allDistricts')}</option>
                            {districts.map(d => <option key={d.id} value={String(d.id)}>{d.name}</option>)}
                        </select>
                    </div>;
                }
                return <fieldset className={formStyles.field} key={param.name}>
                    <legend className={formStyles.label}>{name}</legend>
                    <div className={styles.pickList}>
                        {catalog.categories.filter(c => c.active).map(c => <label className={styles.pickItem} key={c.id}>
                            <input type="checkbox" checked={categories.includes(c.id)}
                                   onChange={e => setCategories(e.target.checked
                                       ? [...categories, c.id] : categories.filter(x => x !== c.id))}/>
                            {c.name}
                        </label>)}
                    </div>
                    <span className={formStyles.hint}>{t('categoriesHint')}</span>
                </fieldset>;
            })}
            <div className={styles.dialogActions}>
                <Button variant="outline" onClick={onClose}>{t('cancel')}</Button>
                <Button type="submit">{t('addTileSubmit')}</Button>
            </div>
        </form>
    </Dialog>;
}
