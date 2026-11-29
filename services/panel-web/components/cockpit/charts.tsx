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

import React, { useId } from "react";
import styles from "./Cockpit.module.scss";

/**
 * Charts drawn as plain SVG. Every chart names itself with <title> and <desc> (read by screen readers) and the tile
 * offers the same numbers as a table. Colours come from CSS variables so light and dark themes both stay legible.
 */

const WIDTH = 640;
const HEIGHT = 260;
const MARGIN = {top: 14, right: 14, bottom: 30, left: 62};

export type ChartSeries = { name: string; values: number[]; tone: 1 | 2 | 3 };

type Common = {
    title: string;
    description: string;
    labels: string[];
    series: ChartSeries[];
    formatValue: (value: number) => string;
    formatTick: (value: number) => string;
};

function niceStep(raw: number): number {
    const exponent = Math.floor(Math.log10(raw));
    const fraction = raw / Math.pow(10, exponent);
    const nice = fraction <= 1 ? 1 : fraction <= 2 ? 2 : fraction <= 5 ? 5 : 10;
    return nice * Math.pow(10, exponent);
}

export function axis(values: number[], includeZero: boolean): { min: number; max: number; ticks: number[] } {
    let min = Math.min(...values, includeZero ? 0 : Infinity);
    let max = Math.max(...values, includeZero ? 0 : -Infinity);
    if (!Number.isFinite(min) || !Number.isFinite(max)) {
        min = 0;
        max = 1;
    }
    if (min === max) {
        max = min + 1;
    }
    const step = niceStep((max - min) / 4);
    min = Math.floor(min / step) * step;
    max = Math.ceil(max / step) * step;
    const ticks: number[] = [];
    for (let v = min; v <= max + step / 2; v += step) {
        ticks.push(Math.round(v * 100) / 100);
    }
    return {min, max, ticks};
}

function xLabelIndexes(count: number): Set<number> {
    const every = Math.max(1, Math.ceil(count / 7));
    const shown = new Set<number>();
    for (let i = 0; i < count; i += every) {
        shown.add(i);
    }
    shown.add(count - 1);
    return shown;
}

function Frame({title, description, children}: React.PropsWithChildren<{ title: string; description: string }>) {
    const id = useId();
    return <svg className={styles.chart}
                viewBox={`0 0 ${WIDTH} ${HEIGHT}`}
                role="img"
                aria-labelledby={`${id}-t ${id}-d`}>
        <title id={`${id}-t`}>{title}</title>
        <desc id={`${id}-d`}>{description}</desc>
        {children}
    </svg>;
}

function Grid({ticks, y, formatTick}: { ticks: number[]; y: (v: number) => number; formatTick: (v: number) => string }) {
    return <g>
        {ticks.map(tick => <g key={tick}>
            <line className={styles.gridLine} x1={MARGIN.left} x2={WIDTH - MARGIN.right} y1={y(tick)} y2={y(tick)}/>
            <text className={styles.axisText} x={MARGIN.left - 8} y={y(tick)} textAnchor="end"
                  dominantBaseline="middle">{formatTick(tick)}</text>
        </g>)}
    </g>;
}

function XLabels({labels, x}: { labels: string[]; x: (i: number) => number }) {
    const shown = xLabelIndexes(labels.length);
    return <g>
        {labels.map((label, i) => shown.has(i) && <text key={i} className={styles.axisText} x={x(i)}
                                                        y={HEIGHT - MARGIN.bottom + 18} textAnchor="middle">
            {label}
        </text>)}
    </g>;
}

export function LineChart({title, description, labels, series, formatValue, formatTick}: Common) {
    const all = series.flatMap(s => s.values);
    const {min, max, ticks} = axis(all, false);
    const innerW = WIDTH - MARGIN.left - MARGIN.right;
    const innerH = HEIGHT - MARGIN.top - MARGIN.bottom;
    const x = (i: number) => MARGIN.left + (labels.length <= 1 ? innerW / 2 : (i * innerW) / (labels.length - 1));
    const y = (v: number) => MARGIN.top + innerH - ((v - min) / (max - min)) * innerH;

    return <Frame title={title} description={description}>
        <Grid ticks={ticks} y={y} formatTick={formatTick}/>
        {min < 0 && max > 0 && <line className={styles.zeroLine} x1={MARGIN.left} x2={WIDTH - MARGIN.right}
                                     y1={y(0)} y2={y(0)}/>}
        {series.map(s => <g key={s.name} data-tone={s.tone} className={styles.seriesLine}>
            {s.values.length > 1 && <polyline points={s.values.map((v, i) => `${x(i)},${y(v)}`).join(' ')}/>}
            {s.values.map((v, i) => <circle key={i} cx={x(i)} cy={y(v)} r={3.5}>
                <title>{`${labels[i]}: ${formatValue(v)}`}</title>
            </circle>)}
        </g>)}
        <XLabels labels={labels} x={x}/>
    </Frame>;
}

export function BarChart({title, description, labels, series, formatValue, formatTick}: Common) {
    const all = series.flatMap(s => s.values);
    const {min, max, ticks} = axis(all, true);
    const innerW = WIDTH - MARGIN.left - MARGIN.right;
    const innerH = HEIGHT - MARGIN.top - MARGIN.bottom;
    const band = innerW / Math.max(labels.length, 1);
    const group = band * 0.72;
    const barWidth = group / series.length;
    const y = (v: number) => MARGIN.top + innerH - ((v - min) / (max - min)) * innerH;
    const center = (i: number) => MARGIN.left + band * i + band / 2;

    return <Frame title={title} description={description}>
        <Grid ticks={ticks} y={y} formatTick={formatTick}/>
        {series.map((s, si) => <g key={s.name} data-tone={s.tone} className={styles.seriesBars}>
            {s.values.map((v, i) => {
                const top = Math.min(y(v), y(0));
                const height = Math.max(Math.abs(y(v) - y(0)), v === 0 ? 0 : 1);
                return <rect key={i} x={center(i) - group / 2 + si * barWidth + 1} y={top}
                             width={Math.max(barWidth - 2, 1)} height={height} rx={2}>
                    <title>{`${labels[i]} · ${s.name}: ${formatValue(v)}`}</title>
                </rect>;
            })}
        </g>)}
        <line className={styles.zeroLine} x1={MARGIN.left} x2={WIDTH - MARGIN.right} y1={y(0)} y2={y(0)}/>
        <XLabels labels={labels} x={center}/>
    </Frame>;
}

export type HBarItem = { label: string; value: number; display: string };

const ROW_HEIGHT = 30;
const LABEL_WIDTH = 190;
const VALUE_WIDTH = 120;

function truncate(text: string, max: number): string {
    return text.length > max ? `${text.slice(0, max - 1)}…` : text;
}

/** Horizontal bars with the label on the left and the value after the bar. */
export function HBarChart({title, description, items}: { title: string; description: string; items: HBarItem[] }) {
    const id = useId();
    const height = Math.max(items.length, 1) * ROW_HEIGHT + 8;
    const max = Math.max(...items.map(i => i.value), 0) || 1;
    const barSpace = WIDTH - LABEL_WIDTH - VALUE_WIDTH;

    return <svg className={styles.chart} viewBox={`0 0 ${WIDTH} ${height}`} role="img"
                aria-labelledby={`${id}-t ${id}-d`}>
        <title id={`${id}-t`}>{title}</title>
        <desc id={`${id}-d`}>{description}</desc>
        {items.map((item, i) => {
            const width = Math.max((item.value / max) * barSpace, item.value > 0 ? 2 : 0);
            const yTop = 4 + i * ROW_HEIGHT;
            return <g key={`${item.label}-${i}`}>
                <text className={styles.axisText} x={LABEL_WIDTH - 8} y={yTop + ROW_HEIGHT / 2} textAnchor="end"
                      dominantBaseline="middle">
                    {truncate(item.label, 28)}
                    <title>{item.label}</title>
                </text>
                <g data-tone={1} className={styles.seriesBars}>
                    <rect x={LABEL_WIDTH} y={yTop + 5} width={width} height={ROW_HEIGHT - 10} rx={3}>
                        <title>{`${item.label}: ${item.display}`}</title>
                    </rect>
                </g>
                <text className={styles.valueText} x={LABEL_WIDTH + width + 8} y={yTop + ROW_HEIGHT / 2}
                      dominantBaseline="middle">{item.display}</text>
            </g>;
        })}
    </svg>;
}
