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

/**
 * Imports the treasurer's historical ledger (bank rows, cash book, fee payments, exemptions) in one transaction.
 * Idempotent by stable key: rows already present are counted as skipped and never touched.
 */
public interface LedgerHistoryImportService {
    /**
     * @param sha256 hex SHA-256 of the raw request body, kept on the import record
     * @param dryRun do everything, report, then roll back
     */
    LedgerHistoryReport importHistory(long actorMemberId, LedgerHistoryImport request, String sha256, boolean dryRun);
}
