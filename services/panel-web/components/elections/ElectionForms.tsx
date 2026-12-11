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

'use client';
import styles from './Elections.module.scss';
export function NumberField({name, label, value, min = 0, max = 1000, required = true}: {name: string; label: string; value?: number | null; min?: number; max?: number; required?: boolean}) {
    return <label className={styles.field}>{label}<input type="number" name={name} defaultValue={value ?? ''} min={min} max={max} step={1} required={required}/></label>;
}
