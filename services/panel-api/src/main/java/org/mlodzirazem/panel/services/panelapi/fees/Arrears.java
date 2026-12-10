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

package org.mlodzirazem.panel.services.panelapi.fees;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

public record Arrears(
    @Nullable LocalDate since,
    LocalDate asOf,
    int months,
    int overdueDues,
    BigDecimal overdueAmount,
    int justifiedDues,
    BigDecimal justifiedAmount
) {
    public static Arrears none(LocalDate asOf) {
        return new Arrears(null, asOf, 0, 0, BigDecimal.ZERO.setScale(2), 0, BigDecimal.ZERO.setScale(2));
    }

    public static Arrears of(
        @Nullable LocalDate since, LocalDate asOf, int overdueDues, BigDecimal overdueAmount,
        int justifiedDues, BigDecimal justifiedAmount
    ) {
        int months = since == null ? 0 : (int) ChronoUnit.MONTHS.between(since, asOf);
        return new Arrears(since, asOf, months, overdueDues, overdueAmount, justifiedDues, justifiedAmount);
    }

    public boolean longerThan(int monthsLimit) {
        return since != null && since.plusMonths(monthsLimit).isBefore(asOf);
    }

    public boolean suspendsElectoralRights() {
        return overdueDues >= ArrearsService.ELECTORAL_RIGHTS_OVERDUE_MONTHS;
    }

    public boolean groundsForExclusion() {
        return longerThan(ArrearsService.EXCLUSION_MONTHS);
    }
}
