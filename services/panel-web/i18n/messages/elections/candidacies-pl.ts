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

import candidaciesEn from "@/i18n/messages/elections/candidacies-en";

const candidaciesPl: typeof candidaciesEn = {
    title: "Kandydatury",
    empty: "Brak kandydatur",
    submit: {
        title: "Zgłoś kandydaturę",
        action: "Zgłoś",
        search: "Szukaj",
        self: "Ja",
    },
    fields: {
        question: "Stanowisko",
        candidate: "Kandydat",
        search: "Szukaj członka",
        parityGroup: "Grupa parytetowa",
    },
    columns: {
        candidate: "Kandydat",
        parityGroup: "Grupa parytetowa",
        consent: "Zgoda",
        warnings: "Ostrzeżenia",
        decision: "Decyzja komisji",
    },
    parityGroups: {
        FEMALE: "Kobieta",
        NON_FEMALE: "Osoba niebędąca kobietą",
    },
    consent: {
        action: "Wyraź zgodę",
        missing: "Brak",
    },
    decisions: {
        ACCEPTED: "Przyjęta",
        REJECTED: "Odrzucona",
        PENDING: "Oczekuje",
    },
    verification: {
        action: "Zapisz decyzję",
        decision: "Decyzja",
    },
    warnings: {
        INCOMPATIBLE_MEMBERSHIP: "Mandat niezgodny ze statutem",
        TERM_LIMIT_EXCEEDED: "Przekroczony limit kadencji",
        SINGLE_PERSON_EXEMPTION_LOST: "Utrata wyjątku dla jednoosobowych",
        FULL_LEGAL_CAPACITY_REQUIRED: "Wymagana pełna zdolność do czynności prawnych",
        DISTRICT_BOARD_SIZE_EXCEEDS_STATUTE: "Skład zarządu ponad statut",
    },
};

export default candidaciesPl;
