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

import java.util.List;
import java.util.Map;

/**
 * unresolvedFeeTransactions/unresolvedFeeAmount: fee income left UNMATCHED (no existing member) and, in the amount,
 * also the share of multi-payer transfers for numbers that do not exist (left unallocated, no payment created).
 * Numbers only: no names, no titles, no IBANs. Member numbers appear solely in {@code unknownMemberNumbers}, which the
 * treasurer needs to fix the file.
 */
public record LedgerHistoryReport(
    boolean dryRun,
    boolean applied,
    @Nullable Long importId,
    boolean bodyAlreadyImported,
    List<Problem> errors,
    Count bankTransactions,
    Count cashOperations,
    Count feePayments,
    Count exemptions,
    Count documents,
    Map<String, Integer> bankTransactionStatuses,
    Dues dues,
    Tariff tariff,
    List<String> unknownMemberNumbers,
    int unresolvedFeeTransactions,
    String unresolvedFeeAmount,
    Map<String, String> amountByKind,
    Balance balance,
    int membersWithShiftedAllocations
) {
    public record Problem(String code, int index, String where) {
    }

    public record Count(int received, int created, int skipped) {
    }

    public record Dues(int membersProcessed, int membersAdmittedOnFirstDay, int created, int updatedExisting,
                       int cancelled, int existingBefore) {
    }

    public record Tariff(String tierCode, boolean tierCreated, boolean rateCreated, String rateInForce) {
    }

    public record Balance(@Nullable String lastBalanceAfter, @Nullable String impliedClosing, int breaks,
                          List<Integer> firstBreakIndexes) {
    }
}
