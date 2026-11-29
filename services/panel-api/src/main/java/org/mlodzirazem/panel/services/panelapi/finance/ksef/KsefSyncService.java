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

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Pulls purchase invoices from KSeF into {@code accounting_documents} (source KSEF), once per KSeF number. Does
 * nothing while the integration is disabled. Only the hash of the XML is kept: the books need the fields, and the
 * original stays in KSeF.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KsefSyncService {
    public record Result(int listed, int created, int skipped, int rejected) {
    }

    private final KsefClient client;
    private final KsefProperties properties;
    private final JdbcClient jdbc;
    private final AuditLog auditLog;
    private final Clock clock;

    @Transactional
    public Result sync(LocalDate from, LocalDate to) {
        if (!properties.enabled()) {
            return new Result(0, 0, 0, 0);
        }

        List<KsefInvoiceRef> refs = client.listPurchaseInvoices(properties.nip(), from, to);
        Fa3Parser parser = new Fa3Parser();
        int created = 0;
        int skipped = 0;
        int rejected = 0;

        for (KsefInvoiceRef ref : refs) {
            if (exists(ref.ksefNumber())) {
                skipped++;
                continue;
            }

            try {
                String xml = client.fetchInvoiceXml(ref.ksefNumber());
                store(ref, xml, parser.parse(xml));
                created++;
            } catch (Fa3Parser.InvalidInvoiceException e) {
                rejected++;
                log.warn("KSeF invoice skipped, the XML is not a usable FA(3) invoice");
            }
        }

        if (created > 0) {
            auditLog.record("finance :: ksef-sync", new AuditPayload(Map.of("created", (long) created,
                "rejected", (long) rejected), List.of(), null));
        }

        return new Result(refs.size(), created, skipped, rejected);
    }

    private boolean exists(String ksefNumber) {
        return jdbc.sql("SELECT count(*) FROM accounting_documents WHERE ksef_number = :n").param("n", ksefNumber)
                   .query(Long.class).single() > 0;
    }

    private void store(KsefInvoiceRef ref, String xml, ParsedInvoice invoice) {
        jdbc.sql("""
            INSERT INTO accounting_documents (document_type, source, number, issue_date, seller_name, seller_nip,
                buyer_nip, net_amount, vat_amount, gross_amount, currency, ksef_number, ksef_received_at,
                ksef_xml_sha256)
            VALUES (CAST(:type AS accounting_document_type), 'KSEF', :number, :issue, :seller, :sellerNip,
                :buyerNip, :net, :vat, :gross, :currency, :ksef, :received, :sha)
            ON CONFLICT (ksef_number) WHERE ksef_number IS NOT NULL DO NOTHING
            """)
            .param("type", invoice.documentType()).param("number", invoice.number())
            .param("issue", invoice.issueDate() != null ? invoice.issueDate() : ref.issueDate())
            .param("seller", invoice.sellerName()).param("sellerNip", invoice.sellerNip())
            .param("buyerNip", invoice.buyerNip()).param("net", invoice.netAmount())
            .param("vat", invoice.vatAmount()).param("gross", invoice.grossAmount())
            .param("currency", "PLN".equals(invoice.currency()) ? "PLN" : invoice.currency())
            .param("ksef", ref.ksefNumber()).param("received", OffsetDateTime.now(clock))
            .param("sha", sha256(xml)).update();
    }

    private static String sha256(String xml) {
        try {
            return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(xml.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
