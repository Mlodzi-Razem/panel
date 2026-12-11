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

export const stateLabels: Record<ElectionState, string> = {
    DRAFT: 'Projekt', NOMINATIONS_OPEN: 'Zgłaszanie kandydatur', VERIFICATION: 'Weryfikacja', READY: 'Gotowe do głosowania', VOTING: 'Głosowanie', VOTING_CLOSED: 'Głosowanie zakończone', RESULT_PUBLISHED: 'Wyniki opublikowane', CANCELLED: 'Anulowane',
};
export const kindLabels = {GENERAL_ASSEMBLY: 'Walne Zgromadzenie', DISTRICT_ASSEMBLY: 'Walne Zgromadzenie Okręgu', SUPPLEMENTARY: 'Wybory uzupełniające', BODY: 'Wybory do organu'};
export const scheduleLabels = {nominationsOpenAt: 'Początek zgłaszania kandydatur', nominationsCloseAt: 'Koniec zgłoszeń', verificationDeadlineAt: 'Termin weryfikacji', campaignEndAt: 'Koniec kampanii', votingOpenAt: 'Początek głosowania', votingCloseAt: 'Koniec głosowania', resultsAnnouncementAt: 'Planowana publikacja wyników'};
export const groupLabels = {FEMALE: 'Osoba kobieca', NON_FEMALE: 'Osoba niekobieca'};
const partsFormat = new Intl.DateTimeFormat('sv-SE', {timeZone: 'Europe/Warsaw', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23'});
export function localInput(value?: string | null): string {
    if (!value) return '';
    return partsFormat.format(new Date(value)).replace(' ', 'T');
}
export function dateTime(value?: string | null): string {
    return value ? new Intl.DateTimeFormat('pl-PL', {timeZone: 'Europe/Warsaw', dateStyle: 'medium', timeStyle: 'short'}).format(new Date(value)) : '—';
}
// Europe/Warsaw has UTC+01 or UTC+02. Reject nonexistent and ambiguous DST times.
export function warsawInstant(value: string): string | null {
    if (!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/.test(value)) return null;
    const utc = Date.parse(`${value}:00Z`);
    if (!Number.isFinite(utc)) return null;
    const matches = [1, 2].map(hours => new Date(utc - hours * 3600000).toISOString()).filter(iso => localInput(iso) === value);
    return matches.length === 1 ? matches[0]! : null;
}
