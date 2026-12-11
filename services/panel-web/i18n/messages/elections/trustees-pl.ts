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

import trusteesEn from "@/i18n/messages/elections/trustees-en";

const trusteesPl: typeof trusteesEn = {
    trustees: {
        title: "Powiernicy",
        columns: {name: "Członek", role: "Rola"},
        roles: {TRUSTEE: "Powiernik", CREDENTIAL_AUTHORITY: "Wydawca poświadczeń"},
        threshold: "Próg odszyfrowania",
        empty: "Nie wyznaczono powierników",
        selectLegend: "Członkowie komisji",
        chair: "Przewodniczący",
        save: "Zapisz powierników",
        saved: "Zapisano powierników",
        appoint: "Wyznacz automatycznie",
        appointConfirm: "Zastąpić powierników wyznaczeniem automatycznym?",
        bodyError: "Nie udało się wczytać składu komisji",
    },
    belenios: {
        title: "System głosowania",
        ballotMode: "Karta do głosowania",
        ballotModes: {PLURALITY: "Zwykła", ACCEPTANCE: "Akceptacyjna"},
        steps: {
            BELENIOS_DRAFT_CREATED: "Wybory utworzone",
            BELENIOS_QUESTIONS_SET: "Pytania ustawione",
            BELENIOS_VOTERS_SET: "Wyborcy ustawieni",
            BELENIOS_CREDENTIALS_GENERATED: "Kody wyborców wygenerowane",
            BELENIOS_TRUSTEES_SET: "Powiernicy ustawieni",
            BELENIOS_DATES_SET: "Terminy ustawione",
            CREDENTIALS_SECRECY_VERIFIED: "Sprawdzono tajność poświadczeń wyborców",
            BELENIOS_VALIDATED: "Przygotowanie zatwierdzone",
        },
        stepDone: "Gotowe",
        stepPending: "Oczekuje",
        setup: "Przygotuj wybory",
        sync: "Synchronizuj",
        tally: "Policz głosy",
        tallyConfirm: "Liczenia głosów nie można cofnąć. Policzyć głosy?",
        fetchResult: "Pobierz wynik",
        progress: {trustees: "Klucze powierników", credentials: "Poświadczenia wyborców"},
    },
    tasks: {
        title: "Twoje zadania w systemie głosowania",
        kinds: {TRUSTEE_KEYS: "Klucz powiernika", TRUSTEE_DECRYPTION: "Odszyfrowanie wyniku"},
        open: "Otwórz",
    },
    turnout: {
        title: "Frekwencja",
        voted: "Zagłosowało",
        rollSize: "Uprawnionych",
        percent: "Frekwencja",
    },
    result: {
        title: "Wynik",
        none: "Brak wyniku",
        status: {TIE_PENDING: "Remis do rozstrzygnięcia", COMPUTED: "Obliczony", APPROVED: "Zatwierdzony"},
        outcome: {ELECTED: "Wybrany", SKIPPED_PARITY: "Pominięty (parytet)", NOT_ELECTED: "Niewybrany", REJECTED_BY_VOTERS: "Odrzucony przez głosujących"},
        groups: {FEMALE: "Kobiety", NON_FEMALE: "Pozostali"},
        columns: {name: "Kandydat", votes: "Głosy", votesFor: "Za", votesAgainst: "Przeciw", votesAbstain: "Wstrzymuję się", group: "Grupa", outcome: "Rezultat"},
        ballotMode: "Karta do głosowania",
        ballotModes: {PLURALITY: "Zwykła", ACCEPTANCE: "Akceptacyjna"},
        seats: "Miejsca do obsadzenia",
        unfilled: "Nieobsadzone miejsca",
        protocol: "Protokół PDF",
        blankVotes: "Głosy puste",
        voted: "Oddane głosy",
        rollSize: "Uprawnionych",
        quorum: "Wymagana frekwencja",
        quorumMet: "Spełniona",
        quorumNotMet: "Niespełniona",
        approvedAt: "Zatwierdzono",
        approvalReference: "Uchwała zatwierdzająca",
        termStart: "Początek kadencji",
    },
    tie: {
        title: "Rozstrzygnij remis",
        rank: "Miejsce",
        submit: "Rozstrzygnij remis",
        confirm: "Kolejność jest ostateczna. Rozstrzygnąć remis?",
    },
    approval: {
        title: "Zatwierdź protokół",
        open: "Zatwierdź protokół",
        termStart: "Początek kadencji",
        warnings: {
            legend: "Potwierdzone ostrzeżenia",
            TERM_LIMIT_EXCEEDED: "Przekroczony limit kadencji",
            SINGLE_PERSON_EXEMPTION_LOST: "Utracone wyłączenie dla organu jednoosobowego",
            FULL_LEGAL_CAPACITY_REQUIRED: "Wymagana pełna zdolność do czynności prawnych",
            DISTRICT_BOARD_SIZE_EXCEEDS_STATUTE: "Zarząd okręgu większy niż dopuszcza statut",
        },
        confirm: "Zatwierdzenie protokołu nadaje mandaty i nie można go cofnąć. Zatwierdzić?",
        submit: "Zatwierdź",
    },
};

export default trusteesPl;
