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

/** Default: KSeF is off, nothing leaves the process. */
public class DisabledKsefClient implements KsefClient {
    private final KsefEnvironment environment;

    public DisabledKsefClient(KsefEnvironment environment) {
        this.environment = environment;
    }

    @Override
    public List<KsefInvoiceRef> listPurchaseInvoices(String buyerNip, LocalDate from, LocalDate to) {
        throw disabled();
    }

    @Override
    public String fetchInvoiceXml(String ksefNumber) {
        throw disabled();
    }

    @Override
    public KsefSessionStatus sessionStatus() {
        return new KsefSessionStatus(KsefSessionStatus.State.DISABLED, environment);
    }

    private static IllegalStateException disabled() {
        return new IllegalStateException("KSeF integration is disabled (panel.finance.ksef.enabled=false)");
    }
}
