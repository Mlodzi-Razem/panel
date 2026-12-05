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

const REF_PATTERN = /^[A-Za-z0-9_.~=+-]{1,1200}$/;
const THREAD_PATTERN = /^spaces\/[A-Za-z0-9_-]{1,128}\/threads\/[A-Za-z0-9_.-]{1,256}$/;

export function validRef(value: string): boolean {
    return REF_PATTERN.test(value);
}

export function validThread(value: string): boolean {
    return THREAD_PATTERN.test(value);
}

export function toRef(resourceName: string): string {
    return resourceName.replaceAll('/', '~');
}
