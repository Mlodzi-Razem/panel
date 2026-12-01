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

import org.junit.jupiter.api.Test;

import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** The templates are the guard against personal data in notifications: they take non-personal parameters only. */
class NotificationKindTest {
    private static final Set<String> PERSONAL_WORDS = Set.of("name", "surname", "firstname", "lastname", "email", "mail",
        "phone", "pesel", "personalid", "address", "candidate", "member", "imie", "nazwisko");

    @Test
    void everyTemplateTakesOnlyTheClosedListOfNonPersonalParameters() {
        for (NotificationKind kind : NotificationKind.values()) {
            assertThat(NotificationKind.ALLOWED_PARAMETERS)
                .as("parameters of %s", kind).containsAll(kind.parameters());
        }
    }

    @Test
    void theClosedListHasNoPersonalField() {
        for (String parameter : NotificationKind.ALLOWED_PARAMETERS) {
            assertThat(PERSONAL_WORDS).as("parameter %s", parameter).doesNotContain(parameter.toLowerCase(Locale.ROOT));
        }
    }

    @Test
    void titlesAndLinksDoNotPointAtAPerson() {
        for (NotificationKind kind : NotificationKind.values()) {
            assertThat(kind.linkTemplate()).startsWith("/").doesNotContain("@", "?");
            assertThat(kind.titleTemplate()).doesNotContain("@");
        }
    }

    @Test
    void everyKindHasAVersionedTemplateKey() {
        for (NotificationKind kind : NotificationKind.values()) {
            assertThat(kind.templateKey()).matches("[a-z.]+\\.v1");
        }
    }

    @Test
    void statutoryDeadlinesAndOwnMandatesAreMandatory() {
        assertThat(NotificationCategory.RECRUITMENT_DEADLINES.mandatory()).isTrue();
        assertThat(NotificationCategory.MANDATES_PERSONAL.mandatory()).isTrue();
        assertThat(NotificationCategory.ANNOUNCEMENTS.mandatory()).isFalse();
    }
}
