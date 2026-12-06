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

const candidaciesEn = {
    title: "Candidacies",
    empty: "No candidacies",
    submit: {
        title: "Submit a candidacy",
        action: "Submit",
        search: "Search",
        self: "Myself",
    },
    fields: {
        question: "Position",
        candidate: "Candidate",
        search: "Search members",
        parityGroup: "Parity group",
    },
    columns: {
        candidate: "Candidate",
        parityGroup: "Parity group",
        consent: "Consent",
        warnings: "Warnings",
        decision: "Commission decision",
    },
    parityGroups: {
        FEMALE: "Woman",
        NON_FEMALE: "Person who is not a woman",
    },
    consent: {
        action: "Give consent",
        missing: "Missing",
    },
    decisions: {
        ACCEPTED: "Accepted",
        REJECTED: "Rejected",
        PENDING: "Pending",
    },
    verification: {
        action: "Record decision",
        decision: "Decision",
    },
    warnings: {
        INCOMPATIBLE_MEMBERSHIP: "Incompatible mandate",
        TERM_LIMIT_EXCEEDED: "Term limit exceeded",
        SINGLE_PERSON_EXEMPTION_LOST: "Single-person exemption lost",
        FULL_LEGAL_CAPACITY_REQUIRED: "Full legal capacity required",
        DISTRICT_BOARD_SIZE_EXCEEDS_STATUTE: "Board size exceeds the statute",
    },
};

export default candidaciesEn;
