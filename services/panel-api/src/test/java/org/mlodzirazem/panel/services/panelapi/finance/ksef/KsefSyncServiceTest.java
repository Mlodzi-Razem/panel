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

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@PostgresTest
class KsefSyncServiceTest extends DomainTestSupport {
    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private AuditLog auditLog;

    @Autowired
    private KsefClient defaultClient;

    @Test
    void defaultClientIsDisabledAndSyncDoesNothing() {
        assertThat(defaultClient).isInstanceOf(DisabledKsefClient.class);
        assertThat(defaultClient.sessionStatus().state()).isEqualTo(KsefSessionStatus.State.DISABLED);
        assertThatThrownBy(() -> defaultClient.fetchInvoiceXml("x")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void syncStoresEachKsefNumberOnce() {
        KsefProperties properties = new KsefProperties(true, KsefEnvironment.TEST, "5260001246", null, false,
            "0 0 0 * * *", 30);
        KsefClient stub = new KsefClient() {
            @Override
            public List<KsefInvoiceRef> listPurchaseInvoices(String buyerNip, LocalDate from, LocalDate to) {
                return List.of(new KsefInvoiceRef("TEST-KSEF-1", LocalDate.of(2026, 10, 15)),
                    new KsefInvoiceRef("TEST-KSEF-2", LocalDate.of(2026, 10, 16)));
            }

            @Override
            public String fetchInvoiceXml(String ksefNumber) {
                return "TEST-KSEF-1".equals(ksefNumber) ? Fa3ParserTest.XML : "<broken";
            }

            @Override
            public KsefSessionStatus sessionStatus() {
                return new KsefSessionStatus(KsefSessionStatus.State.ACTIVE, KsefEnvironment.TEST);
            }
        };
        KsefSyncService service = new KsefSyncService(stub, properties, jdbcClient, auditLog, Clock.systemUTC());

        KsefSyncService.Result first = service.sync(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31));
        KsefSyncService.Result second = service.sync(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31));

        assertThat(first).isEqualTo(new KsefSyncService.Result(2, 1, 0, 1));
        assertThat(second.created()).isZero();
        assertThat(second.skipped()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM accounting_documents WHERE source = 'KSEF'",
            Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT gross_amount FROM accounting_documents WHERE ksef_number = "
            + "'TEST-KSEF-1'", java.math.BigDecimal.class)).isEqualByComparingTo("177.00");
    }
}
