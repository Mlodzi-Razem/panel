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

/**
 * Body of the historical ledger import (format version 1, see GWFIN contract). Every field is nullable and checked by
 * the service, so a bad file produces a report of codes rather than a deserialisation error.
 */
public record LedgerHistoryImport(
    @Nullable Integer formatVersion,
    @Nullable String source,
    @Nullable String accountIban,
    @Nullable String duesStartRule,
    @Nullable String dueThroughMonth,
    @Nullable String rateValidFrom,
    @Nullable String monthlyRate,
    @Nullable String resolutionReference,
    @Nullable List<BankEntry> bankEntries,
    @Nullable List<CashEntry> cashEntries,
    @Nullable List<Exemption> exemptions
) {
    public record BankEntry(
        @Nullable String stableKey,
        @Nullable String bookingDate,
        @Nullable String valueDate,
        @Nullable String amount,
        @Nullable String currency,
        @Nullable String operationType,
        @Nullable String counterpartyName,
        @Nullable String counterpartyIban,
        @Nullable String title,
        @Nullable String balanceAfter,
        @Nullable String kind,
        @Nullable String categoryCode,
        @Nullable List<FeeAllocation> feeAllocations,
        @Nullable Document document,
        @Nullable String note,
        @Nullable List<String> issues
    ) {
    }

    public record FeeAllocation(@Nullable String memberNumber, @Nullable List<String> months, @Nullable String amount) {
    }

    public record Document(@Nullable String type, @Nullable String number) {
    }

    public record CashEntry(
        @Nullable String stableKey,
        @Nullable String date,
        @Nullable String amount,
        @Nullable String categoryCode,
        @Nullable String description,
        @Nullable Document document
    ) {
    }

    public record Exemption(@Nullable String memberNumber, @Nullable List<String> months) {
    }
}
