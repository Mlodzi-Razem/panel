/*
 * Copyright (C) 2025 Stowarzyszenie Młodzi Razem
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

package org.mlodzirazem.panel.services.panelapi.finance;

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@PostgresTest
class FinanceCategoryServiceTest extends DomainTestSupport {
    @Autowired
    private FinanceCategoryService categories;

    @Test
    void addDeactivateAndCategorize() {
        TMember actor = newMember("Skar", "Bnik", "mazowieckie");

        FinanceCategory created = categories.add(actor.getId(), "TEST_NEW", "Nowa", "EXPENSE", null);

        assertThat(categories.categories(false)).extracting(FinanceCategory::code).contains("TEST_NEW", "SKLADKA");
        assertThatThrownBy(() -> categories.add(actor.getId(), "TEST_NEW", "Inna", "EXPENSE", null))
            .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> categories.add(actor.getId(), "bad code", "Zla", "EXPENSE", null))
            .isInstanceOf(RuleViolationException.class);

        jdbc.update("INSERT INTO cash_operations (stable_key, operation_date, amount, recorded_by_id) "
            + "VALUES ('cat-1', '2022-05-01', -3.00, ?)", actor.getId());
        long cashId = jdbc.queryForObject("SELECT id FROM cash_operations WHERE stable_key = 'cat-1'", Long.class);

        categories.categorizeCashOperation(actor.getId(), cashId, "TEST_NEW");
        assertThat(jdbc.queryForObject("SELECT category_id FROM cash_operations WHERE id = ?", Long.class, cashId))
            .isEqualTo(created.id());

        categories.setActive(actor.getId(), created.id(), false);
        assertThat(categories.categories(false)).extracting(FinanceCategory::code).doesNotContain("TEST_NEW");
        assertThatThrownBy(() -> categories.categorizeCashOperation(actor.getId(), cashId, "TEST_NEW"))
            .isInstanceOf(RuleViolationException.class);

        // the assignment made while it was active stays; clearing is allowed
        assertThat(jdbc.queryForObject("SELECT category_id FROM cash_operations WHERE id = ?", Long.class, cashId))
            .isEqualTo(created.id());
        categories.categorizeCashOperation(actor.getId(), cashId, null);
        assertThat(jdbc.queryForObject("SELECT category_id FROM cash_operations WHERE id = ?", Long.class, cashId))
            .isNull();
    }
}
