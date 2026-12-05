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

export const POST_KINDS = ['DISCUSSION', 'QUESTION', 'POLL', 'PRAISE', 'ANNOUNCEMENT'] as const;
export const COMPOSABLE_KINDS = ['DISCUSSION', 'QUESTION', 'POLL', 'PRAISE'] as const;
export const TABS = ['ALL', 'QUESTIONS', 'ANNOUNCEMENTS', 'POLLS'] as const;
export const FEED_STATUSES = ['OK', 'NOT_CONFIGURED', 'DISABLED', 'MISSING', 'UNAVAILABLE', 'GRANT_REQUIRED', 'NO_ACCESS'] as const;
