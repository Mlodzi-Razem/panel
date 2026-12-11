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

package org.mlodzirazem.panel.services.panelapi.notifications;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public enum NotificationKind {
    RECRUITMENT_WINDOW_OPENS(NotificationCategory.RECRUITMENT_DEADLINES, "recruitment-case",
        "Sprawa rekrutacyjna nr {number} czeka na ocenę ZO: okno oceny jest otwarte", "/rekrutacja/{objectId}"),
    RECRUITMENT_WINDOW_CLOSING(NotificationCategory.RECRUITMENT_DEADLINES, "recruitment-case",
        "Sprawa rekrutacyjna nr {number}: okno oceny kończy się {dueDate}", "/rekrutacja/{objectId}"),
    RECRUITMENT_SECOND_ASSESSMENT(NotificationCategory.RECRUITMENT_DEADLINES, "recruitment-case",
        "Sprawa rekrutacyjna nr {number}: druga ocena do {dueDate}", "/rekrutacja/{objectId}"),
    RECRUITMENT_ADMISSION_RESOLUTION(NotificationCategory.RECRUITMENT_DEADLINES, "recruitment-case",
        "Sprawa rekrutacyjna nr {number}: uchwała ZO o przyjęciu do {dueDate}", "/rekrutacja/{objectId}"),
    RECRUITMENT_NEW_CASE(NotificationCategory.RECRUITMENT, "recruitment-case",
        "Nowe zgłoszenie rekrutacyjne nr {number} w Twoim okręgu", "/rekrutacja/{objectId}"),
    RECRUITMENT_DECLARATION_RECEIVED(NotificationCategory.RECRUITMENT, "recruitment-case",
        "Sprawa rekrutacyjna nr {number}: odebrano deklarację", "/rekrutacja/{objectId}"),
    RECRUITMENT_DECLARATION_SCAN_UPLOADED(NotificationCategory.RECRUITMENT, "recruitment-case",
        "Sprawa rekrutacyjna nr {number}: kandydat wgrał deklarację do oceny", "/rekrutacja/{objectId}"),
    RECRUITMENT_ZO_RECOMMENDATION(NotificationCategory.RECRUITMENT, "recruitment-case",
        "Sprawa rekrutacyjna nr {number}: rekomendacja ZO czeka na głosowanie ZK", "/rekrutacja/{objectId}"),
    RECRUITMENT_ZK_VOTING(NotificationCategory.RECRUITMENT, "recruitment-case",
        "Sprawa rekrutacyjna nr {number}: rozpoczęło się głosowanie ZK", "/rekrutacja/{objectId}"),
    RECRUITMENT_CLOSED(NotificationCategory.RECRUITMENT, "recruitment-case",
        "Sprawa rekrutacyjna nr {number} została zamknięta decyzją", "/rekrutacja/{objectId}"),
    MANDATE_GRANTED(NotificationCategory.MANDATES_PERSONAL, "body",
        "Nadano Ci mandat w organie {organ}", "/bodies/{objectId}"),
    MANDATE_ENDED(NotificationCategory.MANDATES_PERSONAL, "body",
        "Zakończono Twój mandat w organie {organ}", "/bodies/{objectId}"),
    MANDATE_VOIDED(NotificationCategory.MANDATES_PERSONAL, "body",
        "Unieważniono wpis Twojego mandatu w organie {organ}", "/bodies/{objectId}"),
    ORGAN_COMPOSITION_CHANGED(NotificationCategory.ORGAN_COMPOSITION, "body",
        "Zmienił się skład organu {organ}", "/bodies/{objectId}"),
    FEE_PAYMENT_BOOKED(NotificationCategory.FEES, "fee-payment",
        "Zaksięgowano Twoją wpłatę składki", "/fees"),
    FEE_ARREARS(NotificationCategory.FEES, "member",
        "Masz zaległość w opłacaniu składek", "/fees"),
    FEE_DISTRICT_SUMMARY(NotificationCategory.FEES_SUMMARY, "district",
        "Podsumowanie składek okręgu {organ}: zaległości ma {count} osób", "/fees"),
    ANNOUNCEMENT_PUBLISHED(NotificationCategory.ANNOUNCEMENTS, "announcement",
        "Nowe ogłoszenie organu {organ}", "/"),
    SYNC_ERROR(NotificationCategory.GOOGLE_SYNC, "body",
        "Synchronizacja z Google organu {organ} zakończyła się błędem ({code})", "/ustawienia/organy"),
    KKW_REQUEST_SUBMITTED(NotificationCategory.ELECTIONS,"kkw-request","Nowy wniosek wyborczy do rozpatrzenia","/wybory/wnioski"),
    KKW_REQUEST_DECIDED(NotificationCategory.ELECTIONS,"kkw-request","Komisja rozpatrzyła Twój wniosek wyborczy","/wybory/wnioski"),
    KKW_CANDIDACY_SUBMITTED(NotificationCategory.ELECTIONS,"election","Nowa kandydatura do weryfikacji","/wybory/{objectId}"),
    KKW_LANTERN_SUBMITTED(NotificationCategory.ELECTIONS,"election","Nowa wersja latarnika do weryfikacji","/wybory/{objectId}"),
    KKW_LANTERN_DECIDED(NotificationCategory.ELECTIONS,"election","Komisja rozpatrzyła Twój latarnik","/wybory/portal/{objectId}"),
    KKW_ASSIGNED(NotificationCategory.ELECTIONS,"election","Przydzielono Ci prowadzenie procedury wyborczej","/wybory/{objectId}"),
    MENTION(NotificationCategory.MENTIONS, "thread",
        "Ktoś wspomniał o Tobie w wątku w Kawiarni", "/kawiarnia"),
    ELECTION_NOMINATIONS_OPENED(NotificationCategory.ELECTIONS, "election",
        "Rozpisano wybory „{election}”: kandydatury można zgłaszać do {dueDate}", "/wybory/{objectId}"),
    ELECTION_NOMINATIONS_CLOSING(NotificationCategory.ELECTIONS, "election",
        "Wybory „{election}”: zgłaszanie kandydatur kończy się {dueDate}", "/wybory/{objectId}"),
    ELECTION_CANDIDACY_SUBMITTED(NotificationCategory.ELECTIONS, "election",
        "Wybory „{election}”: nowa kandydatura czeka na weryfikację komisji", "/wybory/{objectId}"),
    ELECTION_CANDIDACY_DECIDED(NotificationCategory.ELECTIONS, "election",
        "Wybory „{election}”: komisja rozpatrzyła Twoją kandydaturę", "/wybory/{objectId}"),
    ELECTION_VOTING_OPENED(NotificationCategory.ELECTIONS, "election",
        "Wybory „{election}”: głosowanie jest otwarte do {dueDate}", "/wybory/{objectId}"),
    ELECTION_VOTING_CLOSING(NotificationCategory.ELECTIONS, "election",
        "Wybory „{election}”: głosowanie kończy się {dueDate}", "/wybory/{objectId}"),
    ELECTION_RESULTS(NotificationCategory.ELECTIONS, "election",
        "Wybory „{election}”: ogłoszono wyniki", "/wybory/{objectId}"),
    ELECTION_CANCELLED(NotificationCategory.ELECTIONS, "election",
        "Wybory „{election}” zostały odwołane", "/wybory/{objectId}");

    public static final Set<String> ALLOWED_PARAMETERS = Set.of("number", "count", "dueDate", "organ", "code", "election");

    private static final class Placeholders {
        static final Pattern PATTERN = Pattern.compile("\\{([a-zA-Z]+)}");
    }

    private final NotificationCategory category;
    private final String objectType;
    private final String titleTemplate;
    private final String linkTemplate;
    private final Set<String> parameters;

    NotificationKind(NotificationCategory category, String objectType, String titleTemplate, String linkTemplate) {
        this.category = category;
        this.objectType = objectType;
        this.titleTemplate = titleTemplate;
        this.linkTemplate = linkTemplate;

        Set<String> names = new LinkedHashSet<>();
        Matcher matcher = Placeholders.PATTERN.matcher(titleTemplate);

        while (matcher.find()) {
            names.add(matcher.group(1));
        }

        this.parameters = Set.copyOf(names);
    }

    public NotificationCategory category() {
        return category;
    }

    public String objectType() {
        return objectType;
    }

    public String titleTemplate() {
        return titleTemplate;
    }

    public String linkTemplate() {
        return linkTemplate;
    }

    public Set<String> parameters() {
        return parameters;
    }

    public String templateKey() {
        return name().toLowerCase(java.util.Locale.ROOT).replace('_', '.') + ".v1";
    }
}
