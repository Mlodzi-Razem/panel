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

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Categories of bank and cash movements. Authorisation is the caller's (FEES_MANAGE globally); every write is audited
 * with ids and field names only.
 */
public interface FinanceCategoryService {
    List<FinanceCategory> categories(boolean includeInactive);

    /** @param direction INCOME or EXPENSE */
    FinanceCategory add(long actorMemberId, String code, String name, String direction, @Nullable Integer sortOrder);

    /** Existing assignments stay; an inactive category only cannot be picked for new ones. */
    FinanceCategory setActive(long actorMemberId, long categoryId, boolean active);

    /** @param categoryCode null clears the category */
    void categorizeBankTransaction(long actorMemberId, long bankTransactionId, @Nullable String categoryCode);

    /** @param categoryCode null clears the category */
    void categorizeCashOperation(long actorMemberId, long cashOperationId, @Nullable String categoryCode);
}
