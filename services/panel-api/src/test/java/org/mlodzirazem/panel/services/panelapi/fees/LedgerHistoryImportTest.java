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

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryImport.BankEntry;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryImport.CashEntry;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryImport.Document;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryImport.Exemption;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryImport.FeeAllocation;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@PostgresTest
class LedgerHistoryImportTest extends DomainTestSupport {
    private static final String IBAN = "PL61109010140000071219812874";
    private static final String SHA = "a".repeat(63) + "1";

    @Autowired
    private LedgerHistoryImportService service;

    private TMember actor;
    private TMember a;
    private TMember b;

    private void members() {
        actor = newMember("Skar", "Bnik", "mazowieckie");
        a = newMember("Anna", "Testowa", "mazowieckie");
        b = newMember("Bartek", "Probny", "mazowieckie");
        jdbc.update("UPDATE members SET member_id = '000101', member_since = ? WHERE id = ?",
            LocalDate.of(2022, 3, 10), a.getId());
        jdbc.update("UPDATE members SET member_id = '000102', member_since = ? WHERE id = ?",
            LocalDate.of(2022, 3, 1), b.getId());
    }

    private static BankEntry fee(String key, String amount, List<FeeAllocation> allocations, Document doc) {
        return new BankEntry(key, "2022-05-20", "2022-05-20", amount, "PLN", "Przelewy przychodzace", "Platnik",
            null, "skladka", null, "FEE", null, allocations, doc, null, List.of());
    }

    private static BankEntry other(String key, String amount, String kind, String category) {
        return new BankEntry(key, "2022-05-21", null, amount, "PLN", "Inne", null, null, "tytul", null, kind,
            category, null, null, null, List.of());
    }

    private static FeeAllocation share(String number, String amount, String... months) {
        return new FeeAllocation(number, List.of(months), amount);
    }

    private LedgerHistoryImport body(List<BankEntry> bank, List<CashEntry> cash, List<Exemption> exemptions) {
        return new LedgerHistoryImport(1, "test", IBAN, "MONTH_AFTER_ADMISSION", "2022-06", "2022-03-01", "5.00",
            "Stawka historyczna", bank, cash, exemptions);
    }

    private LedgerHistoryImport sample() {
        List<BankEntry> bank = new ArrayList<>();
        // one transfer for two people: A overpays (12 for one month), B underpays (3 for one month)
        bank.add(fee("k1", "15.00", List.of(share("000101", "12.00", "2022-04"), share("000102", "3.00", "2022-04")),
            new Document("INVOICE", "FV/1")));
        bank.add(fee("k2", "5.00", List.of(), null));
        bank.add(fee("k3", "5.00", List.of(share("999999", "5.00", "2022-04")), null));
        bank.add(other("k4", "20.00", "DONATION", "DAROWIZNA"));
        bank.add(other("k5", "-40.00", "EXPENSE", "BIURO"));
        List<CashEntry> cash = List.of(new CashEntry("c1", "2022-05-22", "-12.50", null, "kasa", null));

        return body(bank, cash, List.of(new Exemption("000101", List.of("2022-05"))));
    }

    @Test
    void dryRunReportsAndWritesNothing() {
        members();

        LedgerHistoryReport report = service.importHistory(actor.getId(), sample(), SHA, true);

        assertThat(report.errors()).isEmpty();
        assertThat(report.applied()).isFalse();
        assertThat(report.bankTransactions().created()).isEqualTo(5);
        assertThat(report.unknownMemberNumbers()).containsExactly("999999");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bank_transactions", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bank_statement_imports", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fee_dues", Long.class)).isZero();
    }

    @Test
    void applyCreatesLedgerAndFollowsFeeSemantics() {
        members();

        LedgerHistoryReport report = service.importHistory(actor.getId(), sample(), SHA, false);

        assertThat(report.applied()).isTrue();
        assertThat(report.bankTransactionStatuses()).containsEntry("MATCHED", 1).containsEntry("UNMATCHED", 1)
                                                    .containsEntry("IGNORED", 2);
        assertThat(report.unresolvedFeeTransactions()).isEqualTo(2);
        assertThat(report.unresolvedFeeAmount()).isEqualTo("10.00");
        assertThat(jdbc.queryForObject("SELECT ledger_note FROM bank_transactions WHERE stable_key = 'k3'",
            String.class)).isEqualTo("Import: składka od osoby już nienależącej");
        assertThat(jdbc.queryForObject("SELECT c.code || '|' || t.status || '|' || t.ignored_note FROM bank_transactions t "
            + "JOIN finance_categories c ON c.id = t.category_id WHERE t.stable_key = 'k3'", String.class))
            .isEqualTo("SKLADKA_BYLI|IGNORED|Składka od osoby już nienależącej do stowarzyszenia");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fee_payments p JOIN bank_transactions t ON "
            + "t.id = p.bank_transaction_id WHERE t.stable_key = 'k3'", Long.class)).isZero();
        assertThat(report.feePayments().created()).isEqualTo(2);
        assertThat(report.exemptions().skipped()).isZero();
        assertThat(report.documents().created()).isEqualTo(1);
        assertThat(report.cashOperations().created()).isEqualTo(1);
        assertThat(report.exemptions().created()).isEqualTo(1);
        assertThat(report.tariff().tierCreated()).isTrue();
        assertThat(report.tariff().rateCreated()).isTrue();

        // A: admitted 10 Mar 2022 -> first due April; May exempt -> April and June only
        assertThat(jdbc.queryForList("SELECT to_char(due_month, 'YYYY-MM') FROM fee_dues WHERE member_id = ? "
            + "ORDER BY due_month", String.class, a.getId())).containsExactly("2022-04", "2022-06");
        // B: admitted on the 1st -> March counts (standard rule), through June = 4 dues
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fee_dues WHERE member_id = ?", Long.class, b.getId()))
            .isEqualTo(4);

        // overpayment: 12.00 paid, oldest dues first (April 5 + June 5), 2.00 stays credit
        assertThat(jdbc.queryForObject("SELECT sum(a.amount) FROM fee_payment_allocations a JOIN fee_payments p "
            + "ON p.id = a.payment_id WHERE p.member_id = ?", java.math.BigDecimal.class, a.getId()))
            .isEqualByComparingTo("10.00");
        // underpayment: 3.00 against the first due of B is a partial allocation
        assertThat(jdbc.queryForObject("SELECT sum(a.amount) FROM fee_payment_allocations a JOIN fee_payments p "
            + "ON p.id = a.payment_id WHERE p.member_id = ?", java.math.BigDecimal.class, b.getId()))
            .isEqualByComparingTo("3.00");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fee_payments WHERE bank_transaction_id = "
            + "(SELECT id FROM bank_transactions WHERE stable_key = 'k1')", Long.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT ignored_note FROM bank_transactions WHERE stable_key = 'k4'",
            String.class)).isEqualTo("Darowizna");
        assertThat(jdbc.queryForObject("SELECT status::text FROM bank_transactions WHERE stable_key = 'k5'",
            String.class)).isEqualTo("OUTGOING");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM accounting_document_links", Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fee_adjustments WHERE kind = 'EXEMPTION'",
            Long.class)).isEqualTo(1);
    }

    @Test
    void cashWithdrawalIsMirroredIntoTheCashBookOnce() {
        members();
        LedgerHistoryImport withdrawal = body(List.of(other("w1", "-100.00", "CASH_WITHDRAWAL", "WYPLATA_GOTOWKI")),
            List.of(), List.of());

        service.importHistory(actor.getId(), withdrawal, SHA, false);
        service.importHistory(actor.getId(), withdrawal, SHA, false);

        assertThat(jdbc.queryForObject("SELECT amount FROM cash_operations WHERE stable_key = 'bank-withdrawal:w1'",
            java.math.BigDecimal.class)).isEqualByComparingTo("100.00");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cash_operations", Long.class)).isEqualTo(1);
    }

    @Test
    void secondRunOfTheSameBodyDoesNotDuplicate() {
        members();
        LedgerHistoryReport first = service.importHistory(actor.getId(), sample(), SHA, false);
        long dues = jdbc.queryForObject("SELECT count(*) FROM fee_dues", Long.class);

        LedgerHistoryReport second = service.importHistory(actor.getId(), sample(), SHA, false);

        assertThat(second.bodyAlreadyImported()).isTrue();
        assertThat(second.importId()).isEqualTo(first.importId());
        assertThat(second.bankTransactions().created()).isZero();
        assertThat(second.bankTransactions().skipped()).isEqualTo(5);
        assertThat(second.cashOperations().skipped()).isEqualTo(1);
        assertThat(second.exemptions().created()).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fee_dues", Long.class)).isEqualTo(dues);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fee_payments", Long.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM cash_operations", Long.class)).isEqualTo(1);
    }

    @Test
    void changedBodyReusesRowsByStableKey() {
        members();
        service.importHistory(actor.getId(), sample(), SHA, false);

        LedgerHistoryReport second = service.importHistory(actor.getId(), sample(), "b".repeat(63) + "2", false);

        assertThat(second.bodyAlreadyImported()).isFalse();
        assertThat(second.bankTransactions().created()).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bank_transactions", Long.class)).isEqualTo(5);
    }

    @Test
    void existingDueIsNotOverwritten() {
        members();
        tierAndRate();
        jdbc.update("INSERT INTO fee_dues (member_id, due_month, amount, tier_id, status) VALUES (?, '2022-04-01', "
            + "5.00, (SELECT id FROM fee_tiers WHERE is_default), 'OPEN')", a.getId());
        long id = jdbc.queryForObject("SELECT id FROM fee_dues WHERE member_id = ?", Long.class, a.getId());

        LedgerHistoryReport report = service.importHistory(actor.getId(), sample(), SHA, false);

        assertThat(report.tariff().tierCreated()).isFalse();
        assertThat(report.dues().existingBefore()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fee_dues WHERE id = ?", Long.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM fee_dues WHERE member_id = ? AND due_month = "
            + "'2022-04-01'", Long.class, a.getId())).isEqualTo(1);
    }

    private void tierAndRate() {
        jdbc.update("INSERT INTO fee_tiers (code, name, is_default) VALUES ('STANDARD', 'Standardowa', TRUE)");
        jdbc.update("INSERT INTO fee_tier_rates (tier_id, monthly_amount, valid_from, resolution_reference) "
            + "SELECT id, 5.00, '2022-01-01', 'U/1' FROM fee_tiers WHERE code = 'STANDARD'");
    }

    @Test
    void admissionMonthRuleAddsTheAdmissionMonth() {
        members();
        LedgerHistoryImport request = new LedgerHistoryImport(1, "t", IBAN, "ADMISSION_MONTH", "2022-06",
            "2022-03-01", "5.00", "ref", List.of(), List.of(), List.of());

        service.importHistory(actor.getId(), request, SHA, false);

        assertThat(jdbc.queryForList("SELECT to_char(due_month, 'YYYY-MM') FROM fee_dues WHERE member_id = ? "
            + "ORDER BY due_month", String.class, a.getId()))
            .containsExactly("2022-03", "2022-04", "2022-05", "2022-06");
    }

    @Test
    void futureExemptionMonthsAreAccepted() {
        members();
        LedgerHistoryImport request = body(List.of(), List.of(),
            List.of(new Exemption("000102", List.of("2022-07", "2022-08", "2023-01"))));

        LedgerHistoryReport report = service.importHistory(actor.getId(), request, SHA, false);

        assertThat(report.exemptions().created()).isEqualTo(2);
    }

    @Test
    void invalidFileIsReportedByCodeInDryRunAndRefusedOtherwise() {
        members();
        LedgerHistoryImport bad = body(List.of(fee("k1", "5.00", List.of(share("000101", "4.00", "2022-04")), null),
            other("k1", "1.00", "NOPE", null)), List.of(), List.of());

        LedgerHistoryReport dry = service.importHistory(actor.getId(), bad, SHA, true);

        assertThat(dry.errors()).extracting(LedgerHistoryReport.Problem::code)
                                .contains("ALLOCATION_SUM_MISMATCH", "STABLE_KEY_DUPLICATED", "KIND_INVALID");
        assertThatThrownBy(() -> service.importHistory(actor.getId(), bad, SHA, false))
            .isInstanceOf(RuleViolationException.class);
    }

    @Test
    void balanceChainBreaksAreCounted() {
        members();
        BankEntry first = new BankEntry("b1", "2022-05-01", null, "10.00", "PLN", null, null, null, "t", "110.00",
            "DONATION", null, null, null, null, List.of());
        BankEntry ok = new BankEntry("b2", "2022-05-02", null, "-5.00", "PLN", null, null, null, "t", "105.00",
            "EXPENSE", null, null, null, null, List.of());
        BankEntry broken = new BankEntry("b3", "2022-05-03", null, "-5.00", "PLN", null, null, null, "t", "90.00",
            "EXPENSE", null, null, null, null, List.of());

        LedgerHistoryReport report = service.importHistory(actor.getId(), body(List.of(first, ok, broken), List.of(),
            List.of()), SHA, true);

        assertThat(report.balance().breaks()).isEqualTo(1);
        assertThat(report.balance().firstBreakIndexes()).containsExactly(2);
        assertThat(report.balance().lastBalanceAfter()).isEqualTo("90.00");
    }
}
