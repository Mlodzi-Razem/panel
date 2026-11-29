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

import type { Tile } from "@/panel-api/finance/types";

/** Pure helpers of the dashboard grid (12 columns). Tiles are kept in reading order and packed row by row. */

export const GRID_COLUMNS = 12;

export type TileSize = 'S' | 'M' | 'L';
export type MoveDirection = 'left' | 'right' | 'up' | 'down';

const SIZES: Record<TileSize, { w: number; h: number }> = {
    S: {w: 4, h: 3},
    M: {w: 6, h: 4},
    L: {w: 12, h: 5},
};

/** Statistics are one row of numbers: only the width changes. */
const STAT_SIZES: Record<TileSize, { w: number; h: number }> = {
    S: {w: 3, h: 2},
    M: {w: 6, h: 2},
    L: {w: 12, h: 2},
};

export function inReadingOrder(tiles: readonly Tile[]): Tile[] {
    return [...tiles].sort((a, b) => a.y - b.y || a.x - b.x || a.id.localeCompare(b.id));
}

/** Lays the tiles out in the given order: left to right, a new row when the next one does not fit. */
export function pack(ordered: readonly Tile[], columns: number = GRID_COLUMNS): Tile[] {
    const result: Tile[] = [];
    let x = 0;
    let y = 0;
    let rowHeight = 0;
    for (const tile of ordered) {
        const w = Math.min(Math.max(tile.w, 1), columns);
        if (x + w > columns) {
            y += rowHeight;
            x = 0;
            rowHeight = 0;
        }
        result.push({...tile, x, y, w});
        x += w;
        rowHeight = Math.max(rowHeight, tile.h);
    }
    return result;
}

export function repack(tiles: readonly Tile[]): Tile[] {
    return pack(inReadingOrder(tiles));
}

function rowsOf(tiles: readonly Tile[]): string[][] {
    const rows: string[][] = [];
    let currentY: number | null = null;
    for (const tile of inReadingOrder(tiles)) {
        if (tile.y !== currentY) {
            rows.push([]);
            currentY = tile.y;
        }
        rows[rows.length - 1].push(tile.id);
    }
    return rows;
}

export function canMove(tiles: readonly Tile[], id: string, direction: MoveDirection): boolean {
    const order = inReadingOrder(tiles).map(t => t.id);
    const index = order.indexOf(id);
    if (index < 0) {
        return false;
    }
    if (direction === 'left') {
        return index > 0;
    }
    if (direction === 'right') {
        return index < order.length - 1;
    }
    const rows = rowsOf(tiles);
    const rowIndex = rows.findIndex(row => row.includes(id));
    return direction === 'up' ? rowIndex > 0 : rowIndex < rows.length - 1;
}

/** Left/right swap with the neighbour; up/down jump over the neighbouring row. */
export function moveTile(tiles: readonly Tile[], id: string, direction: MoveDirection): Tile[] {
    if (!canMove(tiles, id, direction)) {
        return repack(tiles);
    }
    const ordered = inReadingOrder(tiles);
    const index = ordered.findIndex(t => t.id === id);
    const moving = ordered[index];
    const without = ordered.filter(t => t.id !== id);

    if (direction === 'left' || direction === 'right') {
        without.splice(direction === 'left' ? index - 1 : index + 1, 0, moving);
        return pack(without);
    }

    const rows = rowsOf(ordered);
    const rowIndex = rows.findIndex(row => row.includes(id));
    if (direction === 'up') {
        const target = rows[rowIndex - 1][0];
        without.splice(without.findIndex(t => t.id === target), 0, moving);
    } else {
        const row = rows[rowIndex + 1];
        const target = row[row.length - 1];
        without.splice(without.findIndex(t => t.id === target) + 1, 0, moving);
    }
    return pack(without);
}

export function sizeOf(tile: Pick<Tile, 'w'>): TileSize {
    return tile.w <= 4 ? 'S' : tile.w <= 6 ? 'M' : 'L';
}

export function resizeTile(tiles: readonly Tile[], id: string, size: TileSize): Tile[] {
    return pack(inReadingOrder(tiles).map(t => {
        if (t.id !== id) {
            return t;
        }
        const target = (t.widget === 'stat' ? STAT_SIZES : SIZES)[size];
        return {...t, w: target.w, h: target.h};
    }));
}

export function removeTile(tiles: readonly Tile[], id: string): Tile[] {
    return pack(inReadingOrder(tiles).filter(t => t.id !== id));
}

export function appendTile(tiles: readonly Tile[], tile: Omit<Tile, 'x' | 'y'>): Tile[] {
    return pack([...inReadingOrder(tiles), {...tile, x: 0, y: 0}]);
}

export function newTileId(): string {
    return `t-${Math.random().toString(36).slice(2, 10)}`;
}
