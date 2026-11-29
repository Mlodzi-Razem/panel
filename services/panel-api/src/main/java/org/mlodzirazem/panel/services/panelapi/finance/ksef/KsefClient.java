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

import java.time.LocalDate;
import java.util.List;

/**
 * Port to the National e-Invoice System. No implementation calls the real service yet: {@link DisabledKsefClient} is
 * the only one, and a real adapter replaces it by providing its own {@code KsefClient} bean once the owner has issued
 * credentials (see docs/adoc/features/ksef.adoc).
 */
public interface KsefClient {
    /** Purchase invoices (the association is the buyer) issued between the dates, both inclusive. */
    List<KsefInvoiceRef> listPurchaseInvoices(String buyerNip, LocalDate from, LocalDate to);

    /** The FA(3) XML of one invoice. */
    String fetchInvoiceXml(String ksefNumber);

    KsefSessionStatus sessionStatus();
}
