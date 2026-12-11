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

import commonEn, { electionErrorsEn } from "@/i18n/messages/elections/common-en";

export const electionErrorsPl: typeof electionErrorsEn = {
    BELENIOS_DISABLED: "System głosowania nie jest włączony.",
    BELENIOS_RESULT_MALFORMED: "System głosowania zwrócił nieczytelny wynik.",
    BELENIOS_SETUP_DEFECTIVE: "Konfiguracja systemu głosowania jest wadliwa.",
    BLANK_VOTE_REQUIRED: "W tych wyborach wymagany jest głos pusty.",
    CANDIDACY_ALREADY_DECIDED: "Kandydatura została już rozstrzygnięta.",
    CANDIDACY_EXISTS: "Ta osoba już kandyduje w tym pytaniu.",
    CANDIDACY_SELF_ONLY: "Kandydaturę zgłasza wyłącznie sam kandydat.",
    CANDIDATE_CONSENT_MISSING: "Kandydat nie wyraził zgody.",
    CANDIDATE_NOT_ELIGIBLE: "Ta osoba nie może kandydować w tych wyborach.",
    CHANGE_REASON_REQUIRED: "Podaj powód zmiany.",
    CHOICES_INVALID: "Liczba wyborów jest nieprawidłowa.",
    CONSENT_ALREADY_RECORDED: "Zgoda została już zapisana.",
    CREDENTIAL_AUTHORITY_UNAVAILABLE: "Wydawca poświadczeń jest niedostępny.",
    DECISION_REQUIRED: "Decyzja jest wymagana.",
    DISTRICT_INVALID: "Okręg jest nieprawidłowy.",
    DISTRICT_NOT_ALLOWED: "Dla tego rodzaju wyborów nie ustawia się okręgu.",
    DISTRICT_REQUIRED: "Okręg jest wymagany.",
    ELECTION_NOT_ACCEPTING_NOMINATIONS: "Wybory nie przyjmują teraz zgłoszeń.",
    ELECTION_NOT_CLOSED: "Głosowanie jeszcze się nie zakończyło.",
    ELECTION_NOT_DRAFT: "Ta zmiana jest możliwa tylko w szkicu.",
    ELECTION_NOT_IN_VERIFICATION: "Wybory nie są w weryfikacji.",
    ELECTION_NOT_READY: "Wybory nie są gotowe.",
    ELECTION_PARAMETERS_LOCKED: "Parametrów nie można już zmieniać.",
    ELECTION_SCHEDULE_LOCKED: "Harmonogramu nie można już zmieniać.",
    ELECTION_TRANSITION_INVALID: "Ta zmiana stanu jest niedozwolona.",
    ELECTION_TRUSTEES_LOCKED: "Powierników nie można już zmieniać.",
    INCOMPATIBLE_MEMBERSHIP: "Ta osoba pełni mandat niezgodny z funkcją.",
    KKW_BODY_INVALID: "Komisja jest nieprawidłowa.",
    MEMBERSHIP_VOIDED: "Członkostwo zostało unieważnione.",
    NOMINATIONS_CLOSED: "Zgłoszenia są zamknięte.",
    NOT_ENOUGH_TRUSTEES: "Brakuje powierników.",
    NO_ACCEPTED_CANDIDACIES: "Brak zaakceptowanych kandydatur.",
    ORDER_TOO_LATE: "Wybory trzeba zarządzić co najmniej 31 dni przed końcem kadencji.",
    PARAMETERS_MISSING: "Parametry wyborów nie są ustawione.",
    PARITY_ALREADY_DECLARED: "Grupa parytetowa została już zadeklarowana.",
    PARITY_DECLARATION_MISSING: "Brakuje deklaracji parytetowej.",
    PARITY_DECLARATION_REQUIRED: "Wymagana jest deklaracja parytetowa.",
    QUESTION_FUNCTION_REQUIRED: "Funkcja pytania jest wymagana.",
    REASON_REQUIRED: "Powód jest wymagany.",
    RESULT_ALREADY_APPROVED: "Wynik został już zatwierdzony.",
    RESULT_ALREADY_COMPUTED: "Wynik został już policzony.",
    RESULT_NOT_COMPUTED: "Wynik nie jest jeszcze policzony.",
    ROLL_ADDRESS_MISSING: "Część uprawnionych nie ma adresu domenowego.",
    ROLL_ALREADY_FROZEN: "Spis został już zamrożony.",
    ROLL_DATE_IN_FUTURE: "Dzień spisu nie może być w przyszłości.",
    ROLL_DATE_REQUIRED: "Dzień spisu jest wymagany.",
    ROLL_NOT_AVAILABLE: "Spis jest niedostępny.",
    ROLL_NOT_FROZEN: "Spis nie został jeszcze zamrożony.",
    SCHEDULE_INCOMPLETE: "Harmonogram jest niepełny.",
    SCHEDULE_ORDER_INVALID: "Daty harmonogramu są w złej kolejności.",
    SEATS_EXCEED_VACANCIES: "Liczba miejsc przekracza liczbę wakatów.",
    SEATS_FULL_MISMATCH: "Pełna liczba miejsc się nie zgadza.",
    SEATS_FULL_REQUIRED: "Pełna liczba miejsc jest wymagana.",
    SEATS_INVALID: "Liczba miejsc jest nieprawidłowa.",
    SETUP_DEFECTIVE: "Konfiguracja głosowania jest wadliwa.",
    VOTING_STILL_OPEN: "Głosowanie w systemie głosowania jeszcze trwa.",
    DECRYPTIONS_MISSING: "Za mało powierników odszyfrowało wynik.",
    SETUP_AWAITING_PARTICIPANTS: "Powiernicy nie skończyli jeszcze tworzenia kluczy.",
    CREDENTIALS_EXPOSED: "Ktoś pobrał prywatne kody do głosowania. Tych wyborów nie można przeprowadzić — odwołaj je i utwórz nowe.",
    SETUP_NOT_VERIFIED: "Konfiguracja głosowania nie została zweryfikowana.",
    TALLY_INVALID: "Zestawienie głosów jest nieprawidłowe.",
    TALLY_NOT_READY: "Zestawienie głosów nie jest gotowe.",
    TALLY_UNKNOWN_CANDIDACY: "Zestawienie zawiera nieznaną kandydaturę.",
    TARGET_BODY_NOT_ELECTED: "Ten organ nie jest wybieralny w tych wyborach.",
    TARGET_BODY_INVALID: "Organ docelowy jest nieprawidłowy.",
    TARGET_BODY_REQUIRED: "Organ docelowy jest wymagany.",
    TARGET_QUESTION_MISSING: "Nie znaleziono pytania.",
    TERM_START_REQUIRED: "Początek kadencji jest wymagany.",
    TIE_ALREADY_RESOLVED: "Remis został już rozstrzygnięty.",
    TIE_ORDER_INVALID: "Kolejność osób z remisu jest nieprawidłowa.",
    TOO_CLOSE_TO_TERM_END: "Wyborów uzupełniających nie przeprowadza się w ostatnich 62 dniach kadencji.",
    TRANSITION_NOT_AVAILABLE: "To przejście jest niedostępne.",
    TRUSTEES_CHAIR_REQUIRED: "Przewodniczący komisji musi być powiernikiem.",
    TRUSTEES_COUNT_INVALID: "Liczba powierników jest nieprawidłowa.",
    TRUSTEES_DUPLICATE: "Powiernik jest wpisany dwa razy.",
    TRUSTEES_NOT_SET: "Powiernicy nie są ustawieni.",
    TRUSTEE_IS_CANDIDATE: "Kandydat nie może być powiernikiem.",
    TRUSTEE_IS_IT_PROXY: "Pełnomocnik ds. IT nie może być powiernikiem.",
    TRUSTEE_LOGIN_MISSING: "Powiernik nie ma loginu.",
    TRUSTEE_NOT_COMMISSION_MEMBER: "Powiernik musi należeć do komisji.",
    TURNOUT_BELOW_MINIMUM: "Frekwencja jest poniżej wymaganego minimum.",
    TURNOUT_INVALID: "Frekwencja jest nieprawidłowa.",
    UNDECIDED_CANDIDACIES: "Niektóre kandydatury czekają na rozstrzygnięcie.",
};

const commonPl: typeof commonEn = {
    title: "Wybory",
    untitled: "Wybory bez nazwy",
    vote: "Przejdź do głosowania",
    newElection: "Nowe wybory",
    empty: "Nie ma jeszcze żadnych wyborów.",
    columns: {
        title: "Nazwa",
        kind: "Rodzaj",
        state: "Stan",
        votingOpen: "Początek głosowania",
        votingClose: "Koniec głosowania",
    },
    kinds: {
        GENERAL_ASSEMBLY: "Walne Zgromadzenie",
        DISTRICT_ASSEMBLY: "Zgromadzenie Okręgu",
        SUPPLEMENTARY: "Wybory uzupełniające",
        BODY: "Wybory do organu",
    },
    states: {
        DRAFT: "Szkic",
        NOMINATIONS_OPEN: "Zgłoszenia otwarte",
        VERIFICATION: "Weryfikacja",
        READY: "Gotowe",
        VOTING: "Głosowanie",
        VOTING_CLOSED: "Głosowanie zamknięte",
        RESULT_PUBLISHED: "Wynik ogłoszony",
        CANCELLED: "Odwołane",
    },
    tabs: {
        kkwWorkflow: "Dokumenty i zespół",
        lanterns: "Latarniki",
        label: "Sekcje wyborów",
        overview: "Ustawienia",
        roll: "Spis wyborców",
        timeline: "Historia",
        candidacies: "Kandydatury",
        trustees: "Powiernicy i głosowanie",
    },
    fields: {
        decisionReference: "Numer uchwały",
        reason: "Powód",
    },
    actions: {
        save: "Zapisz",
        cancel: "Anuluj",
        confirm: "Potwierdź",
    },
    notAvailable: "Nie masz dostępu do wyborów.",
};

export default commonPl;
