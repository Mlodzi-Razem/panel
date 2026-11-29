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

package org.mlodzirazem.panel.services.panelapi.finance.ksef;

import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.time.LocalDate;

/** The fields of an FA(3) invoice that the books need. Amounts are in the invoice currency. */
public record ParsedInvoice(
    String documentType,
    String number,
    @Nullable LocalDate issueDate,
    @Nullable String sellerName,
    @Nullable String sellerNip,
    @Nullable String buyerNip,
    @Nullable BigDecimal netAmount,
    @Nullable BigDecimal vatAmount,
    @Nullable BigDecimal grossAmount,
    String currency
) {
}
