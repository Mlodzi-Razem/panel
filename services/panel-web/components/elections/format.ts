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

import type { ElectionState } from "@/panel-api/elections/types";
import type { Tone } from "@/components/page/Page";

export function electionStateTone(state: ElectionState): Tone {
    switch (state) {
        case 'DRAFT':
            return 'muted';
        case 'NOMINATIONS_OPEN':
        case 'VERIFICATION':
            return 'info';
        case 'READY':
            return 'brand';
        case 'VOTING':
            return 'warning';
        case 'VOTING_CLOSED':
            return 'neutral';
        case 'RESULT_PUBLISHED':
            return 'success';
        case 'CANCELLED':
            return 'danger';
    }
}
