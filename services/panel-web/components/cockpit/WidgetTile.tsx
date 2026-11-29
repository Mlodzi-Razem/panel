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

import React, { useEffect, useMemo, useState } from "react";
import { useFormatter, useTranslations } from "next-intl";
import { ArrowDownIcon, ArrowUpIcon, MinusIcon } from "@phosphor-icons/react/ssr";
import { widgetDataAction } from "@/app/actions/cockpit";
import { BarChart, ChartSeries, HBarChart, LineChart } from "@/components/cockpit/charts";
import styles from "@/components/cockpit/Cockpit.module.scss";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import { ApiError } from "@/panel-api/members/types";
import type { Tile, WidgetData } from "@/panel-api/finance/types";

type State =
    | { status: 'loading' }
    | { status: 'error'; error: ApiError }
    | { status: 'ready'; result: WidgetData };

/** Statistics where a rise is bad news; the others are good when they rise (KSeF documents are neutral). */
const RISE_IS_BAD = new Set(['EXPENSE', 'MISSING_DOCUMENTS']);
const NEUTRAL = new Set(['KSEF_DOCUMENTS']);

export default function WidgetTile({tile, refreshKey}: { tile: Tile; refreshKey: number }) {
    const [state, setState] = useState<State>({status: 'loading'});
    const paramsKey = JSON.stringify(tile.params);

    useEffect(() => {
        let cancelled = false;
        const params = JSON.parse(paramsKey) as Record<string, string>;
        // loading is the state a fresh tile starts in; a refresh keeps the old figures until the new ones arrive
        widgetDataAction(tile.widget, params).then(outcome => {
            if (!cancelled) {
                setState(outcome.ok && outcome.data
                    ? {status: 'ready', result: outcome.data}
                    : {
                        status: 'error',
                        error: outcome.ok ? {status: 502, code: 'INVALID_RESPONSE', message: ''} : outcome.error,
                    });
            }
        });
        return () => {
            cancelled = true;
        };
    }, [tile.widget, paramsKey, refreshKey]);

    if (state.status === 'loading') {
        return <p className={styles.empty} role="status">…</p>;
    }
    if (state.status === 'error') {
        return <ApiErrorNotice error={state.error}/>;
    }
    return <WidgetBody tile={tile} result={state.result}/>;
}

function useMoney() {
    const format = useFormatter();
    return {
        money: (value: string | number) => format.number(Number(value), {style: 'currency', currency: 'PLN'}),
        tick: (value: number) => format.number(value, {notation: 'compact', maximumFractionDigits: 1}),
    };
}

function usePeriod(granularity: 'MONTH' | 'QUARTER' | 'YEAR') {
    const format = useFormatter();
    return (iso: string) => {
        const [year, month] = iso.split('-').map(Number);
        const date = new Date(Date.UTC(year, month - 1, 1));
        if (granularity === 'YEAR') {
            return String(year);
        }
        if (granularity === 'QUARTER') {
            return `Q${Math.floor((month - 1) / 3) + 1} ${year}`;
        }
        return format.dateTime(date, {month: 'short', year: '2-digit', timeZone: 'UTC'});
    };
}

function WidgetBody({tile, result}: { tile: Tile; result: WidgetData }) {
    switch (result.widget) {
        case 'stat':
            return <StatBody result={result.data}/>;
        case 'timeseries':
            return <SeriesBody tile={tile} data={result.data}/>;
        case 'byCategory':
            return <CategoryBody tile={tile} data={result.data}/>;
        case 'table':
            return <TableBody data={result.data}/>;
        case 'collection':
            return <CollectionBody tile={tile} data={result.data}/>;
        case 'arrearsByDistrict':
            return <ArrearsBody tile={tile} data={result.data}/>;
        case 'documentsMissing':
            return <MissingBody data={result.data}/>;
    }
}

function StatBody({result}: { result: Extract<WidgetData, { widget: 'stat' }>['data'] }) {
    const t = useTranslations('cockpit');
    const format = useFormatter();
    const {money} = useMoney();
    const show = (raw: string) => result.unit === 'MONEY' ? money(raw)
        : result.unit === 'PERCENT' ? format.number(Number(raw) / 100, {style: 'percent', minimumFractionDigits: 1})
            : format.number(Number(raw));
    const change = result.change === null || result.change === undefined ? null : Number(result.change);
    const tone = change === null || change === 0 || NEUTRAL.has(result.metric) ? 'neutral'
        : (change > 0) !== RISE_IS_BAD.has(result.metric) ? 'good' : 'bad';
    const Icon = change === null || change === 0 ? MinusIcon : change > 0 ? ArrowUpIcon : ArrowDownIcon;

    return <div className={styles.body}>
        <div className={styles.statValue}>{show(result.value)}</div>
        {change !== null && result.previous !== null && result.previous !== undefined && <span className={styles.trend}
                                                                                              data-tone={tone}>
            <Icon aria-hidden/>
            <span>
                {result.unit === 'PERCENT'
                    ? t('trendPoints', {change: format.number(change, {signDisplay: 'exceptZero', maximumFractionDigits: 1})})
                    : t('trend', {change: result.unit === 'MONEY'
                            ? format.number(change, {style: 'currency', currency: 'PLN', signDisplay: 'exceptZero'})
                            : format.number(change, {signDisplay: 'exceptZero'})})}
            </span>
        </span>}
        <p className={styles.summary}>{t('statPeriod', {from: result.from, to: result.to})}</p>
    </div>;
}

function DataTable({headers, rows, numeric = []}: { headers: string[]; rows: string[][]; numeric?: number[] }) {
    const t = useTranslations('cockpit');
    return <details className={styles.dataDetails}>
        <summary>{t('dataTable')}</summary>
        <table className={styles.dataTable}>
            <thead>
                <tr>{headers.map((h, i) => <th key={i} scope="col" data-numeric={numeric.includes(i)}>{h}</th>)}</tr>
            </thead>
            <tbody>
                {rows.map((row, r) => <tr key={r}>
                    {row.map((cell, c) => <td key={c} data-numeric={numeric.includes(c)}>{cell}</td>)}
                </tr>)}
            </tbody>
        </table>
    </details>;
}

function Legend({series}: { series: ChartSeries[] }) {
    return <ul className={styles.legend}>
        {series.map(s => <li key={s.name}><span className={styles.swatch} data-tone={s.tone} aria-hidden/>{s.name}</li>)}
    </ul>;
}

function SeriesBody({tile, data}: { tile: Tile; data: Extract<WidgetData, { widget: 'timeseries' }>['data'] }) {
    const t = useTranslations('cockpit');
    const {money, tick} = useMoney();
    const period = usePeriod(data.granularity);
    const labels = data.points.map(p => period(p.period));
    const name = t(`values.series.${data.series}`);
    const series: ChartSeries[] = [{name, values: data.points.map(p => Number(p.value)), tone: 1}];
    const common = {
        title: tile.title || t('widgetNames.timeseries'),
        description: t('seriesDescription', {name, count: labels.length}),
        labels, series, formatValue: money, formatTick: tick,
    };

    if (data.points.length === 0) {
        return <p className={styles.empty}>{t('noData')}</p>;
    }
    return <div className={styles.body}>
        {tile.params.style === 'BARS' ? <BarChart {...common}/> : <LineChart {...common}/>}
        <DataTable headers={[t('columns.period'), name]} numeric={[1]}
                   rows={data.points.map((p, i) => [labels[i], money(p.value)])}/>
    </div>;
}

function categoryName(t: ReturnType<typeof useTranslations>, item: { code: string; name?: string | null }) {
    return item.code === 'OTHERS' ? t('others') : item.code === 'UNCATEGORIZED' ? t('uncategorized') : (item.name ?? item.code);
}

function CategoryBody({tile, data}: { tile: Tile; data: Extract<WidgetData, { widget: 'byCategory' }>['data'] }) {
    const t = useTranslations('cockpit');
    const format = useFormatter();
    const {money} = useMoney();
    const percent = (share: string) => format.number(Number(share) / 100, {style: 'percent', maximumFractionDigits: 1});
    const items = data.items.map(i => ({label: categoryName(t, i), value: Number(i.amount), display: money(i.amount)}));

    if (items.length === 0) {
        return <p className={styles.empty}>{t('noData')}</p>;
    }
    return <div className={styles.body}>
        <p className={styles.summary}>{t('categoryTotal', {total: money(data.total)})}</p>
        <HBarChart title={tile.title || t('widgetNames.byCategory')}
                   description={t('categoryDescription', {count: items.length})} items={items}/>
        <DataTable headers={[t('columns.category'), t('columns.amount'), t('columns.share')]} numeric={[1, 2]}
                   rows={data.items.map(i => [categoryName(t, i), money(i.amount), percent(i.share)])}/>
    </div>;
}

function TableBody({data}: { data: Extract<WidgetData, { widget: 'table' }>['data'] }) {
    const t = useTranslations('cockpit');
    const format = useFormatter();
    const {money} = useMoney();
    const cell = (type: string, key: string, value: string | boolean | null | undefined) => {
        if (value === null || value === undefined || value === '') {
            return '—';
        }
        if (type === 'MONEY') {
            return money(String(value));
        }
        if (type === 'DATE') {
            return format.dateTime(new Date(`${value}T00:00:00Z`), {dateStyle: 'medium', timeZone: 'UTC'});
        }
        if (type === 'BOOLEAN') {
            return value ? t('yes') : t('no');
        }
        return key === 'source' ? t(`values.source.${String(value)}`) : String(value);
    };

    if (data.rows.length === 0) {
        return <p className={styles.empty}>{t('noData')}</p>;
    }
    return <div className={styles.body}>
        <table className={styles.dataTable}>
            <thead>
                <tr>{data.columns.map(c => <th key={c.key} scope="col"
                                               data-numeric={c.type === 'MONEY'}>{t(`columns.${c.key}`)}</th>)}</tr>
            </thead>
            <tbody>
                {data.rows.map((row, r) => <tr key={r}>
                    {data.columns.map(c => <td key={c.key}
                                               data-numeric={c.type === 'MONEY'}>{cell(c.type, c.key, row[c.key])}</td>)}
                </tr>)}
            </tbody>
        </table>
    </div>;
}

function CollectionBody({tile, data}: { tile: Tile; data: Extract<WidgetData, { widget: 'collection' }>['data'] }) {
    const t = useTranslations('cockpit');
    const format = useFormatter();
    const {money, tick} = useMoney();
    const period = usePeriod(data.granularity);
    const percent = (rate: string | null | undefined) => rate === null || rate === undefined ? '—'
        : format.number(Number(rate) / 100, {style: 'percent', minimumFractionDigits: 1});
    const labels = data.points.map(p => period(p.period));
    const series: ChartSeries[] = [
        {name: t('expected'), values: data.points.map(p => Number(p.expected)), tone: 2},
        {name: t('collected'), values: data.points.map(p => Number(p.collected)), tone: 1},
    ];

    if (data.points.length === 0 || Number(data.expected) === 0) {
        return <p className={styles.empty}>{t('noData')}</p>;
    }
    return <div className={styles.body}>
        <p className={styles.summary}>{t('collectionSummary', {
            collected: money(data.collected), expected: money(data.expected), rate: percent(data.rate),
        })}</p>
        <BarChart title={tile.title || t('widgetNames.collection')}
                  description={t('collectionDescription', {count: labels.length})}
                  labels={labels} series={series} formatValue={money} formatTick={tick}/>
        <Legend series={series}/>
        <DataTable headers={[t('columns.period'), t('expected'), t('collected'), t('columns.rate')]} numeric={[1, 2, 3]}
                   rows={data.points.map((p, i) => [labels[i], money(p.expected), money(p.collected), percent(p.rate)])}/>
    </div>;
}

function ArrearsBody({tile, data}: { tile: Tile; data: Extract<WidgetData, { widget: 'arrearsByDistrict' }>['data'] }) {
    const t = useTranslations('cockpit');
    const {money} = useMoney();
    const name = (d: { districtName?: string | null }) => d.districtName ?? t('noDistrict');

    if (data.items.length === 0) {
        return <p className={styles.empty}>{t('noArrears')}</p>;
    }
    return <div className={styles.body}>
        <p className={styles.summary}>{t('arrearsTotal', {total: money(data.total)})}</p>
        <HBarChart title={tile.title || t('widgetNames.arrearsByDistrict')}
                   description={t('arrearsDescription', {count: data.items.length})}
                   items={data.items.map(d => ({label: name(d), value: Number(d.amount), display: money(d.amount)}))}/>
        <DataTable headers={[t('columns.district'), t('columns.members'), t('columns.months'), t('columns.amount')]}
                   numeric={[1, 2, 3]}
                   rows={data.items.map(d => [name(d), String(d.members), String(d.months), money(d.amount)])}/>
    </div>;
}

function MissingBody({data}: { data: Extract<WidgetData, { widget: 'documentsMissing' }>['data'] }) {
    const t = useTranslations('cockpit');
    const format = useFormatter();
    const {money} = useMoney();

    if (data.count === 0) {
        return <p className={styles.empty}>{t('noMissing')}</p>;
    }
    return <div className={styles.body}>
        <p className={styles.summary}>{t('missingSummary', {count: data.count, total: money(data.total)})}</p>
        <table className={styles.dataTable}>
            <thead>
                <tr>
                    <th scope="col">{t('columns.date')}</th>
                    <th scope="col">{t('columns.counterparty')}</th>
                    <th scope="col">{t('columns.category')}</th>
                    <th scope="col">{t('columns.kind')}</th>
                    <th scope="col" data-numeric>{t('columns.amount')}</th>
                </tr>
            </thead>
            <tbody>
                {data.items.map((item, i) => <tr key={i}>
                    <td>{format.dateTime(new Date(`${item.date}T00:00:00Z`), {dateStyle: 'medium', timeZone: 'UTC'})}</td>
                    <td>{item.counterparty ?? '—'}</td>
                    <td>{item.category ?? t('uncategorized')}</td>
                    <td>{t(`values.kind.${item.kind}`)}</td>
                    <td data-numeric>{money(item.amount)}</td>
                </tr>)}
            </tbody>
        </table>
    </div>;
}

export function useDefaultTitle(tile: Tile): string {
    const t = useTranslations('cockpit');
    return useMemo(() => tile.title || (tile.widget === 'stat' && tile.params.metric
        ? t(`values.metric.${tile.params.metric}`)
        : t.has(`widgetNames.${tile.widget}`) ? t(`widgetNames.${tile.widget}`) : tile.widget), [tile, t]);
}
