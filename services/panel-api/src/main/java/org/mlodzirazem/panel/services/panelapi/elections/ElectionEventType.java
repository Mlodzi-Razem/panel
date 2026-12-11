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
package org.mlodzirazem.panel.services.panelapi.elections;

public enum ElectionEventType {
    DRAFT_CREATED,
    DRAFT_UPDATED,
    SCHEDULE_SET,
    QUESTIONS_SET,
    TRUSTEES_SET,
    NOMINATIONS_OPENED,
    CANDIDACY_SUBMITTED,
    CANDIDACY_CONSENTED,
    CANDIDACY_VERIFIED,
    CANDIDACY_WITHDRAWN,
    VERIFICATION_STARTED,
    MARKED_READY,
    CANCELLED,
    ROLL_FROZEN,
    CREDENTIALS_PUBLIC_RECEIVED,
    SETUP_VERIFIED,
    OPENED,
    CLOSED,
    TALLY_REQUESTED,
    RESULT_PUBLISHED,
    PROTOCOL_APPROVED,
    MANDATES_GRANTED,
    PARAMETERS_SET,
    PARAMETERS_CORRECTED,
    PARITY_DECLARED,
    PARITY_UNREACHABLE,
    TRUSTEES_APPOINTED,
    TRUSTEE_EXCLUDED,
    SCHEDULE_WARNING,
    RESULT_COMPUTED,
    TIE_PENDING,
    TIE_RESOLVED,
    SEATS_UNFILLED,
    MANDATE_ENDED,
    BELENIOS_DRAFT_CREATED,
    BALLOT_MODE_SET,
    BELENIOS_QUESTIONS_SET,
    BELENIOS_VOTERS_SET,
    BELENIOS_CREDENTIALS_GENERATED,
    BELENIOS_TRUSTEES_SET,
    BELENIOS_DATES_SET,
    BELENIOS_VALIDATED,
    SETUP_FAILED,
    CREDENTIALS_SECRECY_VERIFIED,
    TALLY_RELEASED
}
