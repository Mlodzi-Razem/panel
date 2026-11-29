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

package org.mlodzirazem.panel.services.panelapi.finance.impl;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.finance.FinanceCategory;
import org.mlodzirazem.panel.services.panelapi.finance.FinanceCategoryService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
class DefaultFinanceCategoryService implements FinanceCategoryService {
    private static final Pattern CODE = Pattern.compile("[A-Z][A-Z0-9_]{0,63}");
    private static final String COLUMNS = "id, code, name, direction::text AS direction, active, sort_order";

    private final JdbcClient jdbc;
    private final AuditLog auditLog;

    @Override
    @Transactional(readOnly = true)
    public List<FinanceCategory> categories(boolean includeInactive) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM finance_categories "
                + (includeInactive ? "" : "WHERE active ") + "ORDER BY sort_order, code")
                   .query(DefaultFinanceCategoryService::map).list();
    }

    @Override
    @Transactional
    public FinanceCategory add(
        long actorMemberId, String code, String name, String direction, @Nullable Integer sortOrder
    ) {
        if (code == null || !CODE.matcher(code.strip()).matches()) {
            throw new RuleViolationException("CATEGORY_CODE_INVALID",
                "The code is upper-case letters, digits and underscores, starting with a letter");
        }

        if (name == null || name.isBlank()) {
            throw new RuleViolationException("CATEGORY_NAME_REQUIRED", "A name is required");
        }

        if (!"INCOME".equals(direction) && !"EXPENSE".equals(direction)) {
            throw new RuleViolationException("CATEGORY_DIRECTION_INVALID", "The direction is INCOME or EXPENSE");
        }

        String normalised = code.strip();

        if (jdbc.sql("SELECT count(*) FROM finance_categories WHERE code = :code").param("code", normalised)
                .query(Long.class).single() > 0) {
            throw new ConflictException("CATEGORY_CODE_TAKEN", "A category with this code exists", List.of("code"));
        }

        int order = sortOrder != null ? sortOrder : "INCOME".equals(direction) ? 95 : 295;

        FinanceCategory created = jdbc.sql("""
            INSERT INTO finance_categories (code, name, direction, sort_order, created_by_user_id)
            VALUES (:code, :name, CAST(:direction AS finance_direction), :order, :actor)
            RETURNING """ + " " + COLUMNS)
                                      .param("code", normalised).param("name", name.strip())
                                      .param("direction", direction).param("order", order)
                                      .param("actor", actorMemberId)
                                      .query(DefaultFinanceCategoryService::map).single();

        auditLog.record("finance :: category-add", AuditPayload.of("categoryId", created.id())
                                                               .withFields(List.of("code", "direction", "name")));

        return created;
    }

    @Override
    @Transactional
    public FinanceCategory setActive(long actorMemberId, long categoryId, boolean active) {
        FinanceCategory updated = jdbc.sql("""
            UPDATE finance_categories SET active = :active, updated_at = CURRENT_TIMESTAMP, updated_by_user_id = :actor
            WHERE id = :id RETURNING """ + " " + COLUMNS)
                                      .param("active", active).param("actor", actorMemberId)
                                      .param("id", categoryId)
                                      .query(DefaultFinanceCategoryService::map).optional()
                                      .orElseThrow(() -> new NotFoundException("Finance category", categoryId));

        auditLog.record("finance :: category-active", AuditPayload.of("categoryId", categoryId)
                                                                  .withFields(List.of("active")));

        return updated;
    }

    @Override
    @Transactional
    public void categorizeBankTransaction(long actorMemberId, long bankTransactionId, @Nullable String categoryCode) {
        categorize("bank_transactions", "Bank transaction", "finance :: bank-transaction-categorize",
            actorMemberId, bankTransactionId, categoryCode);
    }

    @Override
    @Transactional
    public void categorizeCashOperation(long actorMemberId, long cashOperationId, @Nullable String categoryCode) {
        categorize("cash_operations", "Cash operation", "finance :: cash-operation-categorize",
            actorMemberId, cashOperationId, categoryCode);
    }

    private void categorize(
        String table, String what, String operation, long actor, long id, @Nullable String categoryCode
    ) {
        Long categoryId = null;

        if (categoryCode != null) {
            var row = jdbc.sql("SELECT id, active FROM finance_categories WHERE code = :code")
                          .param("code", categoryCode)
                          .query((rs, n) -> new Object[]{rs.getLong("id"), rs.getBoolean("active")}).optional()
                          .orElseThrow(() -> new RuleViolationException("CATEGORY_UNKNOWN", "Unknown category"));

            if (!(Boolean) row[1]) {
                throw new RuleViolationException("CATEGORY_INACTIVE", "The category is inactive");
            }

            categoryId = (Long) row[0];
        }

        int updated = jdbc.sql("UPDATE " + table + " SET category_id = :category, updated_at = CURRENT_TIMESTAMP, "
                + "updated_by_user_id = :actor WHERE id = :id")
                          .param("category", categoryId).param("actor", actor).param("id", id).update();

        if (updated == 0) {
            throw new NotFoundException(what, id);
        }

        auditLog.record(operation, AuditPayload.of("id", id).withFields(List.of("categoryId")));
    }

    private static FinanceCategory map(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new FinanceCategory(rs.getLong("id"), rs.getString("code"), rs.getString("name"),
            rs.getString("direction"), rs.getBoolean("active"), rs.getInt("sort_order"));
    }
}
