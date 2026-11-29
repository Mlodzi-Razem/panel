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

import React, { useState, useTransition } from "react";
import { useRouter } from "next/navigation";
import { useTranslations } from "next-intl";
import {
    createDashboardAction,
    deleteDashboardAction,
    duplicateDashboardAction,
    saveDashboardAction,
} from "@/app/actions/cockpit";
import Button from "@/components/button/Button";
import AddTileDialog, { DistrictOption } from "@/components/cockpit/AddTileDialog";
import styles from "@/components/cockpit/Cockpit.module.scss";
import {
    appendTile,
    canMove,
    inReadingOrder,
    moveTile,
    MoveDirection,
    removeTile,
    resizeTile,
    sizeOf,
    TileSize,
} from "@/components/cockpit/layout";
import WidgetTile, { useDefaultTitle } from "@/components/cockpit/WidgetTile";
import Dialog from "@/components/dialog/Dialog";
import { ErrorStatus } from "@/components/form/ActionForm";
import formStyles from "@/components/form/Form.module.scss";
import type { Catalog, Dashboard, Tile } from "@/panel-api/finance/types";
import type { ApiError } from "@/panel-api/members/types";

type NameDialog = { kind: 'create' | 'duplicate' } | null;

const MOVES: { direction: MoveDirection; symbol: string }[] = [
    {direction: 'left', symbol: '←'},
    {direction: 'right', symbol: '→'},
    {direction: 'up', symbol: '↑'},
    {direction: 'down', symbol: '↓'},
];

export default function CockpitBoard({dashboards, current, catalog, districts, canManage}: {
    dashboards: Dashboard[];
    current: Dashboard;
    catalog: Catalog;
    districts: DistrictOption[];
    canManage: boolean;
}) {
    const t = useTranslations('cockpit');
    const router = useRouter();
    const [pending, startTransition] = useTransition();
    const [editing, setEditing] = useState(false);
    const [draft, setDraft] = useState<Tile[]>(current.layout);
    const [name, setName] = useState(current.name);
    const [adding, setAdding] = useState(false);
    const [nameDialog, setNameDialog] = useState<NameDialog>(null);
    const [newName, setNewName] = useState('');
    const [newShared, setNewShared] = useState(false);
    const [error, setError] = useState<ApiError | null>(null);
    const [refreshKey, setRefreshKey] = useState(0);
    const [syncedId, setSyncedId] = useState(current.id);

    // another dashboard (or a saved one coming back from the server) replaces the working copy
    if (syncedId !== current.id) {
        setSyncedId(current.id);
        setEditing(false);
        setDraft(current.layout);
        setName(current.name);
        setError(null);
    }

    const tiles = editing ? draft : current.layout;
    const ordered = inReadingOrder(tiles);

    const open = (id: number) => router.push(`/finanse/kokpit?d=${id}`);

    const startEditing = () => {
        setDraft(current.layout);
        setName(current.name);
        setError(null);
        setEditing(true);
    };

    const run = (work: () => Promise<{ ok: true } | { ok: false; error: ApiError }>, after: () => void) => {
        setError(null);
        startTransition(async () => {
            const outcome = await work();
            if (outcome.ok) {
                after();
            } else {
                setError(outcome.error);
            }
        });
    };

    const save = () => run(async () => {
        const outcome = await saveDashboardAction(current.id, draft, name.trim() === current.name ? undefined : name);
        return outcome.ok ? {ok: true} : outcome;
    }, () => {
        setEditing(false);
        router.refresh();
    });

    const confirmName = () => {
        const kind = nameDialog?.kind;
        run(async () => {
            const outcome = kind === 'create'
                ? await createDashboardAction(newName, newShared)
                : await duplicateDashboardAction(current.id, newName, newShared);
            if (outcome.ok && outcome.data) {
                open(outcome.data.id);
                return {ok: true};
            }
            return outcome.ok ? {ok: false, error: {status: 502, code: 'INVALID_RESPONSE', message: ''}} : outcome;
        }, () => setNameDialog(null));
    };

    const remove = () => {
        if (!window.confirm(t('deleteConfirm', {name: current.name}))) {
            return;
        }
        run(async () => deleteDashboardAction(current.id), () => router.push('/finanse/kokpit'));
    };

    const askName = (kind: 'create' | 'duplicate') => {
        setNewName(kind === 'duplicate' ? t('copyName', {name: current.name}) : '');
        setNewShared(false);
        setError(null);
        setNameDialog({kind});
    };

    return <div className={styles.root}>
        <div className={styles.toolbar} role="group" aria-label={t('toolbar')}>
            <div className={formStyles.field}>
                <label className={formStyles.label} htmlFor="cockpit-dashboard">{t('dashboard')}</label>
                <select id="cockpit-dashboard" className={formStyles.input} value={current.id} disabled={editing}
                        onChange={e => open(Number(e.target.value))}>
                    {dashboards.map(d => <option key={d.id} value={d.id}>
                        {d.name}{d.shared ? ` (${t('shared')})` : ''}
                    </option>)}
                </select>
            </div>
            {editing && <div className={`${formStyles.field} ${styles.nameField}`}>
                <label className={formStyles.label} htmlFor="cockpit-name">{t('dashboardName')}</label>
                <input id="cockpit-name" className={formStyles.input} value={name} maxLength={80}
                       onChange={e => setName(e.target.value)}/>
            </div>}
            <span className={styles.toolbarSpacer}/>
            {editing ? <>
                <Button variant="outline" onClick={() => setAdding(true)} disabled={tiles.length >= catalog.maxTiles}>
                    {t('addTile')}
                </Button>
                <Button onClick={save} disabled={pending || name.trim() === ''}>{t('save')}</Button>
                <Button variant="outline" onClick={() => setEditing(false)} disabled={pending}>{t('cancel')}</Button>
            </> : <>
                <Button variant="outline" onClick={() => setRefreshKey(k => k + 1)}>{t('refresh')}</Button>
                {current.editable && <Button variant="outline" onClick={startEditing}>{t('edit')}</Button>}
                <Button variant="outline" onClick={() => askName('duplicate')}>{t('duplicate')}</Button>
                <Button variant="outline" onClick={() => askName('create')}>{t('newDashboard')}</Button>
                {current.editable && !current.defaultDashboard && <Button variant="danger" onClick={remove}
                                                                         disabled={pending}>{t('delete')}</Button>}
            </>}
        </div>
        {editing && <p className={styles.status} role="status">
            {current.shared ? t('editingShared') : t('editingHint')}
        </p>}
        {error && !nameDialog && <ErrorStatus error={error}/>}

        {ordered.length === 0
            ? <p className={styles.empty}>{t('emptyDashboard')}</p>
            : <div className={styles.grid}>
                {ordered.map(tile => <TileCard key={tile.id} tile={tile} editing={editing} tiles={tiles}
                                               refreshKey={refreshKey}
                                               onChange={setDraft}/>)}
            </div>}

        <AddTileDialog open={adding} onClose={() => setAdding(false)} catalog={catalog} districts={districts}
                       onAdd={tile => setDraft(appendTile(draft, tile))}/>

        <Dialog open={nameDialog !== null} title={nameDialog?.kind === 'create' ? t('newDashboard') : t('duplicate')}
                onClose={() => setNameDialog(null)}>
            <form className={formStyles.form} onSubmit={event => {
                event.preventDefault();
                confirmName();
            }} aria-label={t('dashboardName')}>
                <div className={formStyles.field}>
                    <label className={formStyles.label} htmlFor="cockpit-new-name">{t('dashboardName')}</label>
                    <input id="cockpit-new-name" className={formStyles.input} value={newName} maxLength={80} required
                           onChange={e => setNewName(e.target.value)}/>
                </div>
                {canManage && <label className={styles.pickItem}>
                    <input type="checkbox" checked={newShared} onChange={e => setNewShared(e.target.checked)}/>
                    {t('makeShared')}
                </label>}
                {error && <ErrorStatus error={error}/>}
                <div className={styles.dialogActions}>
                    <Button variant="outline" onClick={() => setNameDialog(null)}>{t('cancel')}</Button>
                    <Button type="submit" disabled={pending || newName.trim() === ''}>{t('create')}</Button>
                </div>
            </form>
        </Dialog>
    </div>;
}

function TileCard({tile, tiles, editing, refreshKey, onChange}: {
    tile: Tile;
    tiles: Tile[];
    editing: boolean;
    refreshKey: number;
    onChange: (tiles: Tile[]) => void;
}) {
    const t = useTranslations('cockpit');
    const title = useDefaultTitle(tile);
    const size = sizeOf(tile);

    return <section className={styles.tile} data-editing={editing} aria-label={title}
                    style={{
                        '--col': `${tile.x + 1} / span ${tile.w}`,
                        '--row': `${tile.y + 1} / span ${tile.h}`,
                        '--rows': tile.h,
                    } as React.CSSProperties}>
        <div className={styles.tileHeader}>
            <h2 className={styles.tileTitle}>{title}</h2>
            {editing && <div className={styles.tileControls} role="group" aria-label={t('tileControls', {title})}>
                {MOVES.map(m => <button key={m.direction} type="button" className={styles.iconButton}
                                        disabled={!canMove(tiles, tile.id, m.direction)}
                                        aria-label={t(`move.${m.direction}`, {title})}
                                        onClick={() => onChange(moveTile(tiles, tile.id, m.direction))}>
                    {m.symbol}
                </button>)}
                {(['S', 'M', 'L'] as TileSize[]).map(s => <button key={s} type="button" className={styles.iconButton}
                                                                  aria-pressed={size === s}
                                                                  aria-label={t('resize', {title, size: t(`size.${s}`)})}
                                                                  onClick={() => onChange(resizeTile(tiles, tile.id, s))}>
                    {s}
                </button>)}
                <button type="button" className={styles.iconButton} aria-label={t('removeTile', {title})}
                        onClick={() => onChange(removeTile(tiles, tile.id))}>
                    ×
                </button>
            </div>}
        </div>
        <WidgetTile tile={tile} refreshKey={refreshKey}/>
    </section>;
}
