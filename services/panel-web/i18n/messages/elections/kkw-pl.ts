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

import kkwEn from "@/i18n/messages/elections/kkw-en";

const kkwPl: typeof kkwEn = {
    sections: {
        details: "Wybory",
        schedule: "Harmonogram",
        parameters: "Organ i mandaty",
        ballot: "Karta do głosowania",
        transition: "Zmiana stanu",
        parity: "Parytet",
        roll: "Spis wyborców",
        derived: "Terminy",
        events: "Historia",
    },
    facts: {
        title: "Nazwa",
        kind: "Rodzaj",
        state: "Stan",
        kkw: "Komisja",
        district: "Okręg",
        decisionReference: "Numer uchwały",
        createdAt: "Utworzono",
        notSet: "Nie ustalono",
    },
    schedule: {
        nominationsOpenAt: "Początek zgłaszania kandydatur",
        nominationsCloseAt: "Koniec zgłaszania kandydatur",
        verificationDeadlineAt: "Termin weryfikacji",
        campaignEndAt: "Koniec kampanii",
        votingOpenAt: "Początek głosowania",
        votingCloseAt: "Koniec głosowania",
        resultsAnnouncementAt: "Ogłoszenie wyników",
    },
    parameters: {
        targetBody: "Organ",
        seatsToFill: "Liczba miejsc do obsadzenia",
        seatsFull: "Pełny skład organu",
        rollDate: "Dzień spisu",
        blankVote: "Głos pusty",
        ballotMode: "Karta do głosowania",
        ballotModes: {PLURALITY: "Zwykła", ACCEPTANCE: "Akceptacyjna"},
        tieRule: "Zasada przy remisie",
        minTurnoutPercent: "Minimalna frekwencja (%)",
        yes: "Tak",
        no: "Nie",
        tieRules: {
            KKW_DECISION: "Rozstrzyga komisja",
        },
        empty: "Wybierz organ",
    },
    ballot: {
        body: "Organ",
        seats: "Miejsca",
        maxChoices: "Maksimum wyborów",
    },
    transition: {
        target: "Nowy stan",
        empty: "Wybierz stan",
        none: "Brak dostępnych zmian stanu.",
    },
    parity: {
        seatsFull: "Pełny skład organu",
        cap: "Limit na grupę",
        remainingFemale: "Pozostałe miejsca, grupa kobiet",
        remainingNonFemale: "Pozostałe miejsca, pozostałe osoby",
        withoutDeclaration: "Osoby bez deklaracji",
        unreachable: "Parytet jest nieosiągalny",
        ok: "Parytet jest osiągalny",
        notAvailable: "Najpierw ustal parametry.",
    },
    roll: {
        policy: "Zasada",
        entries: "Uprawnieni",
        frozenAt: "Zamrożono",
        freeze: "Zamroź spis",
        none: "Spis nie został jeszcze zamrożony.",
        preview: {
            title: "Podgląd spisu",
            asOf: "Dzień spisu",
            today: "Liczone na dziś",
            eligible: "Uprawnieni",
            excluded: "Wykluczeni",
            missingAddress: "Bez adresu domenowego",
            number: "Numer",
            name: "Imię i nazwisko",
            reasons: "Powody",
            reason: {
                NOT_ORDINARY: "Nie jest członkiem zwykłym",
                NOT_ACTIVE: "Nie jest aktywnym członkiem",
                SUSPENDED: "Zawieszony",
                ARREARS: "Zaległości (co najmniej 4 miesiące)",
                NO_DISTRICT: "Poza tym okręgiem",
                TEST_ALLOWLIST: "Poza listą testową",
            },
        },
    },
    derived: {
        silenceFrom: "Cisza wyborcza od",
        silenceUntil: "Cisza wyborcza do",
        resultDeadline: "Termin wyniku",
        appealsUntil: "Odwołania do",
        rulingUntil: "Rozstrzygnięcie do",
    },
    events: {
        empty: "Brak zdarzeń.",
        fields: "Pola",
    },
    create: {
        title: "Nowe wybory",
        kind: "Rodzaj",
        kkwBody: "Komisja",
        districtBody: "Okręg",
        districtEmpty: "Bez okręgu",
        kkwEmpty: "Wybierz komisję",
        submit: "Utwórz wybory",
    },
    eventTypes: {
        DRAFT_CREATED: "Utworzono projekt wyborów",
        DRAFT_UPDATED: "Zmieniono projekt wyborów",
        SCHEDULE_SET: "Ustalono harmonogram",
        QUESTIONS_SET: "Ustalono pytania",
        TRUSTEES_SET: "Wybrano powierników",
        NOMINATIONS_OPENED: "Otwarto zgłaszanie kandydatur",
        CANDIDACY_SUBMITTED: "Zgłoszono kandydaturę",
        CANDIDACY_CONSENTED: "Kandydat wyraził zgodę",
        CANDIDACY_VERIFIED: "Zweryfikowano kandydaturę",
        CANDIDACY_WITHDRAWN: "Wycofano kandydaturę",
        VERIFICATION_STARTED: "Rozpoczęto weryfikację",
        MARKED_READY: "Wybory gotowe do głosowania",
        CANCELLED: "Anulowano wybory",
        ROLL_FROZEN: "Zamrożono spis wyborców",
        CREDENTIALS_PUBLIC_RECEIVED: "Odebrano publiczne poświadczenia",
        SETUP_VERIFIED: "Zweryfikowano konfigurację głosowania",
        OPENED: "Otwarto głosowanie",
        CLOSED: "Zamknięto głosowanie",
        TALLY_REQUESTED: "Zażądano liczenia głosów",
        RESULT_PUBLISHED: "Opublikowano wynik",
        PROTOCOL_APPROVED: "Zatwierdzono protokół",
        MANDATES_GRANTED: "Nadano mandaty",
        PARAMETERS_SET: "Ustalono parametry",
        PARAMETERS_CORRECTED: "Skorygowano parametry",
        PARITY_DECLARED: "Złożono deklarację parytetową",
        PARITY_UNREACHABLE: "Parytet nieosiągalny",
        TRUSTEES_APPOINTED: "Powołano powierników",
        TRUSTEE_EXCLUDED: "Wykluczono powiernika",
        SCHEDULE_WARNING: "Ostrzeżenie o harmonogramie",
        RESULT_COMPUTED: "Obliczono wynik",
        TIE_PENDING: "Oczekuje rozstrzygnięcie remisu",
        TIE_RESOLVED: "Rozstrzygnięto remis",
        SEATS_UNFILLED: "Miejsca pozostały nieobsadzone",
        MANDATE_ENDED: "Zakończono mandat",
        BELENIOS_DRAFT_CREATED: "Utworzono projekt głosowania",
        BALLOT_MODE_SET: "Ustalono rodzaj karty",
        BELENIOS_QUESTIONS_SET: "Przesłano pytania do głosowania",
        BELENIOS_VOTERS_SET: "Przesłano spis do głosowania",
        BELENIOS_CREDENTIALS_GENERATED: "Wygenerowano kody do głosowania",
        BELENIOS_TRUSTEES_SET: "Przesłano powierników do głosowania",
        BELENIOS_DATES_SET: "Przesłano terminy głosowania",
        BELENIOS_VALIDATED: "Zatwierdzono konfigurację głosowania",
        SETUP_FAILED: "Konfiguracja głosowania nie powiodła się",
        CREDENTIALS_SECRECY_VERIFIED: "Sprawdzono, że nikt nie pobrał prywatnych kodów",
        TALLY_RELEASED: "Udostępniono wyniki liczenia",
    },
};

export default kkwPl;
