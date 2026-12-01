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

import org.mlodzirazem.panel.services.panelapi.persistence.entity.fee.BankTransactionStatus;

import java.io.InputStream;
import java.util.List;

public interface BankImportService {
    long MAX_FILE_BYTES = 10L * 1024 * 1024;

    StatementReport preview(long actorMemberId, InputStream statement, String fileName);

    StatementReport apply(long actorMemberId, InputStream statement, String fileName);

    PagedResult<StatementImportView> imports(int page, int size);

    PagedResult<BankTransactionView> transactions(BankTransactionStatus status, int page, int size);

    BankTransactionView transaction(long transactionId);

    BankTransactionView assign(long actorMemberId, long transactionId, List<Split> splits, boolean rememberIban);

    BankTransactionView ignore(long actorMemberId, long transactionId, String note);

    BankTransactionView reopen(long actorMemberId, long transactionId, String reason);
}
