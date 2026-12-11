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
// 10 MB in decimal units; identical to the API's raw byte limit.
export const MAX_LANTERN_GRAPHIC_BYTES = 10_000_000;
export const LANTERN_GRAPHIC_TYPES = ['image/png','image/jpeg'] as const;
export function graphicError(file: Pick<File,'size'|'type'>): string | null {
    if (file.size > MAX_LANTERN_GRAPHIC_BYTES) return 'Grafika nie może przekraczać 10 MB.';
    if (file.size === 0 || !LANTERN_GRAPHIC_TYPES.some(type => type === file.type)) return 'Wybierz niepusty plik PNG lub JPEG.';
    return null;
}

// An unselected optional file input can arrive as an empty File after
// FormData / Server Action serialization (including a synthetic filename).
// Never validate a file when the user explicitly requested removal.
export function optionalGraphicFile(value: FormDataEntryValue | null, remove = false): File | undefined | null {
    if (remove || value === null || value === '') return undefined;
    if (!(value instanceof File)) return null;
    if (value.size === 0 && (!value.name ||
        ((!value.type || value.type === 'application/octet-stream') &&
            ['undefined', 'null', 'blob'].includes(value.name)))) return undefined;
    return graphicError(value) ? null : value;
}
