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

import accountsEn from "@/i18n/messages/accounts-en";

const accountsPl: typeof accountsEn = {
    activation: {
        metaTitle: "Aktywacja konta",
        title: "Ustaw hasło",
        password: "Nowe hasło",
        repeat: "Powtórz hasło",
        submit: "Aktywuj konto",
        submitting: "Aktywujemy…",
        errors: {
            tooShort: "Hasło musi mieć co najmniej 12 znaków.",
            mismatch: "Hasła się różnią.",
            invalid: "Google nie przyjął tego hasła. Wybierz inne.",
            unavailable: "Ten link jest już nieaktywny.",
            error: "Nie udało się aktywować konta. Spróbuj ponownie za chwilę.",
        },
        unavailable: {
            title: "Link jest nieaktywny",
            body: "Poproś Zarząd Okręgu o nowy link.",
        },
        done: {
            title: "Konto jest aktywne",
            signIn: "Zaloguj się",
        },
    },
    member: {
        title: "Konto Workspace",
        state: {
            PENDING: "W trakcie zakładania",
            CREATED: "Czeka na aktywację",
            ACTIVATED: "Aktywne",
            FAILED: "Nie założone",
        },
        expires: "Link ważny do {date}",
        resend: "Wyślij nowy link",
        resent: "Wysłano nowy link",
    },
};

export default accountsPl;
