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

package org.mlodzirazem.panel.services.panelapi.fees.impl;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.bankimport.Ibans;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryImport;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryImport.BankEntry;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryImport.CashEntry;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryImport.Document;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryImport.Exemption;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryImport.FeeAllocation;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryImportService;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryReport;
import org.mlodzirazem.panel.services.panelapi.fees.ResolvedFee;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.fee.TFeeAdjustmentRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.fee.TMemberFeeTierRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.MembershipType;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMemberRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Historical ledger import. It reuses the fee semantics instead of inventing its own:
 * <ul>
 * <li>dues are the ones {@link DuesSynchronizer} computes (tier, rate in force, REMOVED rule, exemptions give no due);
 * the only extra is the {@code ADMISSION_MONTH} start rule, which adds the admission month the standard rule skips;</li>
 * <li>payments are allocated first-in-first-out by the synchronizer, exactly as on every later change, so the months
 * named in the file are a cross-check (reported), not a second allocation that the next sync would discard;</li>
 * <li>exemptions are {@code fee_adjustments}, never zero-amount dues (the table forbids them).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
class DefaultLedgerHistoryImportService implements LedgerHistoryImportService {
    private static final int MAX_ERRORS = 50;
    private static final int BATCH = 100;
    private static final Pattern MEMBER_NUMBER = Pattern.compile("\\d{6}");
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
    private static final String NOT_CLASSIFIED = "Niesklasyfikowane";
    private static final String EXEMPTION_JUSTIFICATION = "Import historyczny: macierz zwolnień";
    private static final String FORMER_MEMBER_CATEGORY = "SKLADKA_BYLI";
    private static final String FORMER_MEMBER_NOTE = "Składka od osoby już nienależącej do stowarzyszenia";
    private static final String WITHDRAWAL_KEY_PREFIX = "bank-withdrawal:";

    private enum Kind {
        FEE, DONATION, REFUND, EXPENSE, CASH_WITHDRAWAL, BANK_FEE, OTHER_INCOME, UNCLASSIFIED;

        @Nullable String defaultCategory() {
            return switch (this) {
                case FEE -> "SKLADKA";
                case DONATION -> "DAROWIZNA";
                case REFUND -> "ZWROT";
                case OTHER_INCOME -> "INNY_PRZYCHOD";
                case CASH_WITHDRAWAL -> "WYPLATA_GOTOWKI";
                case BANK_FEE -> "OPLATY_PROWIZJE";
                case EXPENSE -> "INNY_WYDATEK";
                case UNCLASSIFIED -> null;
            };
        }
    }

    private enum StartRule {
        ADMISSION_MONTH, MONTH_AFTER_ADMISSION
    }

    private record Category(long id, String name) {
    }

    private record Prepared(
        BigDecimal amount, LocalDate booking, @Nullable LocalDate value, @Nullable BigDecimal balanceAfter, Kind kind,
        @Nullable String categoryCode, List<Allocation> allocations
    ) {
    }

    private record Allocation(String memberNumber, TreeSet<YearMonth> months, BigDecimal amount) {
    }

    private record PreparedCash(LocalDate date, BigDecimal amount, @Nullable String categoryCode) {
    }

    private record Header(StartRule rule, YearMonth through, LocalDate rateFrom, BigDecimal rate, String reference,
                          String iban) {
    }

    private static final class Errors {
        final List<LedgerHistoryReport.Problem> list = new ArrayList<>();

        void add(String code, int index, String where) {
            if (list.size() < MAX_ERRORS) {
                list.add(new LedgerHistoryReport.Problem(code, index, where));
            }
        }
    }

    private static final class Counter {
        int received;
        int created;
        int skipped;

        LedgerHistoryReport.Count count() {
            return new LedgerHistoryReport.Count(received, created, skipped);
        }
    }

    private final JdbcClient jdbc;
    private final EntityManager entityManager;
    private final TMemberRepository members;
    private final TMemberFeeTierRepository assignments;
    private final TFeeAdjustmentRepository adjustments;
    private final DuesSynchronizer synchronizer;
    private final FeeLock lock;
    private final AuditLog auditLog;
    private final Clock clock;

    @Override
    @Transactional
    public LedgerHistoryReport importHistory(
        long actorMemberId, LedgerHistoryImport request, String sha256, boolean dryRun
    ) {
        lock.acquire();

        if (!SHA256.matcher(sha256).matches()) {
            throw new RuleViolationException("LEDGER_HASH_INVALID", "The body hash must be lowercase hex SHA-256");
        }

        Errors errors = new Errors();
        Header header = header(request, errors);
        List<BankEntry> bank = request.bankEntries() == null ? List.of() : request.bankEntries();
        List<CashEntry> cash = request.cashEntries() == null ? List.of() : request.cashEntries();
        List<Exemption> exemptions = request.exemptions() == null ? List.of() : request.exemptions();

        Map<String, Category> categories = new HashMap<>();
        jdbc.sql("SELECT id, code, name FROM finance_categories").query((rs, n) -> {
            categories.put(rs.getString("code"), new Category(rs.getLong("id"), rs.getString("name")));
            return 0;
        }).list();

        List<Prepared> bankPrepared = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();

        for (int i = 0; i < bank.size(); i++) {
            bankPrepared.add(prepareBank(bank.get(i), i, categories, seenKeys, errors));
        }

        List<PreparedCash> cashPrepared = new ArrayList<>();
        Set<String> seenCash = new HashSet<>();

        for (int i = 0; i < cash.size(); i++) {
            cashPrepared.add(prepareCash(cash.get(i), i, categories, seenCash, errors));
        }

        List<TreeSet<YearMonth>> exemptionMonths = new ArrayList<>();

        for (int i = 0; i < exemptions.size(); i++) {
            exemptionMonths.add(prepareExemption(exemptions.get(i), i, errors));
        }

        if (!errors.list.isEmpty()) {
            if (!dryRun) {
                throw new RuleViolationException("LEDGER_IMPORT_INVALID",
                    "The file has " + errors.list.size() + " problem(s); run with dryRun=true for the list");
            }

            return invalid(errors, bank.size(), cash.size(), exemptions.size());
        }

        Objects.requireNonNull(header);
        return execute(actorMemberId, request, sha256, dryRun, header, bank, bankPrepared, cash, cashPrepared,
            exemptions, exemptionMonths, categories);
    }

    // ------------------------------------------------------------------ validation

    private @Nullable Header header(LedgerHistoryImport r, Errors errors) {
        boolean ok = true;

        if (r.formatVersion() == null || r.formatVersion() != 1) {
            errors.add("FORMAT_VERSION_UNSUPPORTED", 0, "header");
            ok = false;
        }

        StartRule rule = null;
        YearMonth through = null;
        LocalDate rateFrom = null;
        BigDecimal rate = null;
        String iban = r.accountIban() == null ? null : Ibans.tryNormalise(r.accountIban()).orElse(null);

        try {
            rule = StartRule.valueOf(String.valueOf(r.duesStartRule()));
        } catch (IllegalArgumentException e) {
            errors.add("DUES_START_RULE_INVALID", 0, "header");
        }

        try {
            through = YearMonth.parse(String.valueOf(r.dueThroughMonth()));
        } catch (DateTimeParseException e) {
            errors.add("DUE_THROUGH_MONTH_INVALID", 0, "header");
        }

        try {
            rateFrom = LocalDate.parse(String.valueOf(r.rateValidFrom()));

            if (rateFrom.getDayOfMonth() != 1) {
                errors.add("RATE_VALID_FROM_NOT_FIRST_DAY", 0, "header");
            }
        } catch (DateTimeParseException e) {
            errors.add("RATE_VALID_FROM_INVALID", 0, "header");
        }

        rate = money(r.monthlyRate());

        if (rate == null || rate.signum() <= 0) {
            errors.add("MONTHLY_RATE_INVALID", 0, "header");
        }

        if (r.resolutionReference() == null || r.resolutionReference().isBlank()) {
            errors.add("RESOLUTION_REFERENCE_REQUIRED", 0, "header");
        }

        if (iban == null) {
            errors.add("ACCOUNT_IBAN_INVALID", 0, "header");
        }

        if (!ok || rule == null || through == null || rateFrom == null || rateFrom.getDayOfMonth() != 1
            || rate == null || rate.signum() <= 0 || r.resolutionReference() == null
            || r.resolutionReference().isBlank() || iban == null) {
            return null;
        }

        return new Header(rule, through, rateFrom, rate, r.resolutionReference().strip(), iban);
    }

    private Prepared prepareBank(
        BankEntry e, int i, Map<String, Category> categories, Set<String> seen, Errors errors
    ) {
        String where = "bankEntries";

        if (e.stableKey() == null || e.stableKey().isBlank() || e.stableKey().length() > 200) {
            errors.add("STABLE_KEY_INVALID", i, where);
        } else if (!seen.add(e.stableKey())) {
            errors.add("STABLE_KEY_DUPLICATED", i, where);
        }

        LocalDate booking = date(e.bookingDate());
        LocalDate value = e.valueDate() == null ? null : date(e.valueDate());
        BigDecimal amount = money(e.amount());
        BigDecimal balance = e.balanceAfter() == null ? null : money(e.balanceAfter());
        Kind kind = enumOf(Kind.class, e.kind());

        if (booking == null) {
            errors.add("BOOKING_DATE_INVALID", i, where);
        }

        if (e.valueDate() != null && value == null) {
            errors.add("VALUE_DATE_INVALID", i, where);
        }

        if (amount == null || amount.signum() == 0) {
            errors.add("AMOUNT_INVALID", i, where);
        }

        if (e.balanceAfter() != null && balance == null) {
            errors.add("BALANCE_INVALID", i, where);
        }

        if (kind == null) {
            errors.add("KIND_INVALID", i, where);
        }

        if (e.currency() != null && !"PLN".equals(e.currency())) {
            errors.add("CURRENCY_UNSUPPORTED", i, where);
        }

        checkCategory(e.categoryCode(), categories, i, where, errors);
        checkDocument(e.document(), i, where, errors);

        List<Allocation> allocations = new ArrayList<>();

        if (e.feeAllocations() != null && !e.feeAllocations().isEmpty()) {
            if (kind != Kind.FEE || amount == null || amount.signum() <= 0) {
                errors.add("ALLOCATIONS_ONLY_FOR_FEE_INCOME", i, where);
            }

            BigDecimal sum = BigDecimal.ZERO;

            for (FeeAllocation a : e.feeAllocations()) {
                BigDecimal part = money(a.amount());
                TreeSet<YearMonth> months = monthList(a.months());

                if (a.memberNumber() == null || !MEMBER_NUMBER.matcher(a.memberNumber()).matches()) {
                    errors.add("MEMBER_NUMBER_INVALID", i, where);
                }

                if (part == null || part.signum() <= 0 || months == null || months.isEmpty()) {
                    errors.add("ALLOCATION_INVALID", i, where);
                } else {
                    sum = sum.add(part);
                    allocations.add(new Allocation(String.valueOf(a.memberNumber()), months, part));
                }
            }

            if (amount != null && kind == Kind.FEE && sum.compareTo(amount) != 0) {
                errors.add("ALLOCATION_SUM_MISMATCH", i, where);
            }
        }

        if (kind == Kind.FEE && amount != null && amount.signum() < 0) {
            errors.add("FEE_ROW_NEGATIVE", i, where);
        }

        return new Prepared(amount == null ? BigDecimal.ZERO : amount, booking == null ? LocalDate.EPOCH : booking,
            value, balance, kind == null ? Kind.UNCLASSIFIED : kind, e.categoryCode(), allocations);
    }

    private PreparedCash prepareCash(
        CashEntry e, int i, Map<String, Category> categories, Set<String> seen, Errors errors
    ) {
        String where = "cashEntries";

        if (e.stableKey() == null || e.stableKey().isBlank() || e.stableKey().length() > 200) {
            errors.add("STABLE_KEY_INVALID", i, where);
        } else if (!seen.add(e.stableKey())) {
            errors.add("STABLE_KEY_DUPLICATED", i, where);
        }

        LocalDate date = date(e.date());
        BigDecimal amount = money(e.amount());

        if (date == null) {
            errors.add("DATE_INVALID", i, where);
        }

        if (amount == null || amount.signum() == 0) {
            errors.add("AMOUNT_INVALID", i, where);
        }

        checkCategory(e.categoryCode(), categories, i, where, errors);
        checkDocument(e.document(), i, where, errors);

        return new PreparedCash(date == null ? LocalDate.EPOCH : date, amount == null ? BigDecimal.ZERO : amount,
            e.categoryCode());
    }

    private TreeSet<YearMonth> prepareExemption(Exemption e, int i, Errors errors) {
        TreeSet<YearMonth> months = monthList(e.months());

        if (e.memberNumber() == null || !MEMBER_NUMBER.matcher(e.memberNumber()).matches()) {
            errors.add("MEMBER_NUMBER_INVALID", i, "exemptions");
        }

        if (months == null || months.isEmpty()) {
            errors.add("MONTHS_INVALID", i, "exemptions");
            return new TreeSet<>();
        }

        return months;
    }

    private static void checkCategory(
        @Nullable String code, Map<String, Category> categories, int i, String where, Errors errors
    ) {
        if (code != null && !categories.containsKey(code)) {
            errors.add("CATEGORY_UNKNOWN", i, where);
        }
    }

    private static void checkDocument(@Nullable Document d, int i, String where, Errors errors) {
        if (d != null && (enumOf(DocType.class, d.type()) == null || d.number() == null || d.number().isBlank())) {
            errors.add("DOCUMENT_INVALID", i, where);
        }
    }

    private enum DocType {
        INVOICE, RECEIPT
    }

    private static <E extends Enum<E>> @Nullable E enumOf(Class<E> type, @Nullable String raw) {
        try {
            return raw == null ? null : Enum.valueOf(type, raw);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static @Nullable LocalDate date(@Nullable String raw) {
        try {
            return raw == null ? null : LocalDate.parse(raw);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static @Nullable BigDecimal money(@Nullable String raw) {
        if (raw == null) {
            return null;
        }

        try {
            BigDecimal value = new BigDecimal(raw.strip());
            return value.stripTrailingZeros().scale() > 2 ? null : value.setScale(2);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static @Nullable TreeSet<YearMonth> monthList(@Nullable List<String> raw) {
        if (raw == null) {
            return null;
        }

        try {
            TreeSet<YearMonth> months = new TreeSet<>();
            raw.forEach(m -> months.add(YearMonth.parse(m)));
            return months;
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static LedgerHistoryReport invalid(Errors errors, int bank, int cash, int exemptions) {
        LedgerHistoryReport.Count none = new LedgerHistoryReport.Count(0, 0, 0);

        return new LedgerHistoryReport(true, false, null, false, List.copyOf(errors.list),
            new LedgerHistoryReport.Count(bank, 0, 0), new LedgerHistoryReport.Count(cash, 0, 0), none,
            new LedgerHistoryReport.Count(exemptions, 0, 0), none, Map.of(),
            new LedgerHistoryReport.Dues(0, 0, 0, 0, 0, 0), new LedgerHistoryReport.Tariff("", false, false, ""),
            List.of(), 0, "0.00", Map.of(), new LedgerHistoryReport.Balance(null, null, 0, List.of()), 0);
    }

    // ------------------------------------------------------------------ execution

    private LedgerHistoryReport execute(
        long actor, LedgerHistoryImport request, String sha256, boolean dryRun, Header header,
        List<BankEntry> bank, List<Prepared> bankPrepared, List<CashEntry> cash, List<PreparedCash> cashPrepared,
        List<Exemption> exemptions, List<TreeSet<YearMonth>> exemptionMonths, Map<String, Category> categories
    ) {
        LocalDate today = LocalDate.now(clock);
        OffsetDateTime now = OffsetDateTime.now(clock);

        Set<String> numbers = new TreeSet<>();
        bankPrepared.forEach(p -> p.allocations().forEach(a -> numbers.add(a.memberNumber())));
        exemptions.forEach(e -> numbers.add(e.memberNumber()));
        Map<String, Long> memberIds = memberIds(numbers);
        Set<String> unknown = new TreeSet<>();

        LedgerHistoryReport.Tariff tariff = tariff(actor, header);

        Optional<Long> existingImport = jdbc.sql(
            "SELECT id FROM bank_statement_imports WHERE account_iban = :iban AND file_sha256 = :sha")
                                            .param("iban", header.iban()).param("sha", sha256)
                                            .query(Long.class).optional();
        boolean already = existingImport.isPresent();
        long importId = existingImport.orElseGet(() -> insertImport(actor, request, sha256, header, bankPrepared));

        Set<String> existingKeys = existingKeys("bank_transactions", "account_iban", header.iban(),
            bank.stream().map(BankEntry::stableKey).toList());
        Set<String> existingCashKeys = existingKeys("cash_operations", null, null,
            cash.stream().map(CashEntry::stableKey).toList());

        Counter txCount = new Counter();
        Counter paymentCount = new Counter();
        Counter docCount = new Counter();
        Counter cashCount = new Counter();
        Counter exemptionCount = new Counter();
        Map<String, Integer> statuses = new TreeMap<>();
        Map<String, Map<YearMonth, BigDecimal>> explicit = new HashMap<>();
        Map<String, Long> documentIds = new HashMap<>();
        int unresolvedFee = 0;
        BigDecimal unresolvedAmount = BigDecimal.ZERO;
        int matched = 0;
        int unmatched = 0;
        int outgoing = 0;
        int duplicates = 0;

        for (int i = 0; i < bank.size(); i++) {
            BankEntry e = bank.get(i);
            Prepared p = bankPrepared.get(i);
            txCount.received++;

            if (existingKeys.contains(e.stableKey())) {
                txCount.skipped++;
                duplicates++;
                continue;
            }

            List<Allocation> resolved = new ArrayList<>();
            BigDecimal unknownPart = BigDecimal.ZERO;

            for (Allocation a : p.allocations()) {
                if (memberIds.containsKey(a.memberNumber())) {
                    resolved.add(a);
                } else {
                    unknown.add(a.memberNumber());
                    unknownPart = unknownPart.add(a.amount());
                }
            }

            String status;
            String note = null;
            String categoryOverride = null;

            if (p.amount().signum() < 0) {
                status = "OUTGOING";
                outgoing++;
            } else if (p.kind() == Kind.FEE) {
                if (resolved.isEmpty() && !p.allocations().isEmpty()) {
                    // every named payer is no longer a member (not in the register): booked as their fee, not matched
                    status = "IGNORED";
                    note = FORMER_MEMBER_NOTE;
                    categoryOverride = FORMER_MEMBER_CATEGORY;
                    unresolvedFee++;
                    unresolvedAmount = unresolvedAmount.add(p.amount());
                } else if (resolved.isEmpty()) {
                    status = "UNMATCHED";
                    unresolvedFee++;
                    unmatched++;
                    unresolvedAmount = unresolvedAmount.add(p.amount());
                } else {
                    unresolvedAmount = unresolvedAmount.add(unknownPart);
                    status = "MATCHED";
                    matched++;
                }
            } else {
                status = "IGNORED";
                note = p.categoryCode() != null ? categories.get(p.categoryCode()).name()
                    : p.kind().defaultCategory() != null ? categories.get(p.kind().defaultCategory()).name()
                    : NOT_CLASSIFIED;
            }

            String categoryCode = categoryOverride != null ? categoryOverride
                : p.categoryCode() != null ? p.categoryCode() : p.kind().defaultCategory();
            Long categoryId = categoryCode == null ? null : categories.get(categoryCode).id();

            Map<String, Object> params = new HashMap<>();
            params.put("import", importId);
            params.put("iban", header.iban());
            params.put("key", e.stableKey());
            params.put("booking", p.booking());
            params.put("value", p.value());
            params.put("amount", p.amount());
            params.put("cpName", e.counterpartyName());
            params.put("cpIban", e.counterpartyIban());
            params.put("title", e.title() == null ? "" : e.title());
            params.put("status", status);
            params.put("method", "MATCHED".equals(status) ? "MANUAL" : null);
            params.put("ignored", note);
            params.put("decidedBy", "UNMATCHED".equals(status) || "OUTGOING".equals(status) ? null : actor);
            params.put("decidedAt", "UNMATCHED".equals(status) || "OUTGOING".equals(status) ? null : now);
            params.put("actor", actor);
            params.put("category", categoryId);
            params.put("balance", p.balanceAfter());
            params.put("opType", e.operationType());
            params.put("ledgerNote", ledgerNote(e.note(), p.kind() == Kind.FEE && p.amount().signum() > 0, p.allocations().size(), resolved.size()));

            long txId = jdbc.sql("""
                INSERT INTO bank_transactions (import_id, account_iban, stable_key, booking_date, value_date, amount,
                    currency, counterparty_name, counterparty_iban, title, status, match_method, ignored_note,
                    decided_by_id, decided_at, created_by_user_id, category_id, balance_after, operation_type,
                    ledger_note)
                VALUES (:import, :iban, :key, :booking, :value, :amount, 'PLN', :cpName, :cpIban, :title,
                    CAST(:status AS bank_transaction_status), CAST(:method AS bank_match_method), :ignored,
                    :decidedBy, :decidedAt, :actor, :category, :balance, :opType, :ledgerNote)
                RETURNING id
                """).params(params).query(Long.class).single();

            txCount.created++;
            statuses.merge(status, 1, Integer::sum);

            if ("MATCHED".equals(status)) {
                LocalDate paidOn = p.booking().isAfter(today) ? today : p.booking();

                for (Allocation a : resolved) {
                    paymentCount.received++;
                    jdbc.sql("""
                        INSERT INTO fee_payments (member_id, amount, paid_on, source, bank_transaction_id, note,
                            recorded_by_id, created_by_user_id)
                        VALUES (:member, :amount, :paidOn, 'BANK', :tx, :note, :actor, :actor)
                        """)
                        .param("member", memberIds.get(a.memberNumber())).param("amount", a.amount())
                        .param("paidOn", paidOn).param("tx", txId)
                        .param("note", "Import historyczny księgi, miesiące: " + months(a.months()))
                        .param("actor", actor).update();
                    paymentCount.created++;
                    Map<YearMonth, BigDecimal> perMonth = explicit.computeIfAbsent(a.memberNumber(),
                        k -> new TreeMap<>());
                    spread(a, header.rate(), perMonth);
                }
            }

            if (e.document() != null) {
                link(actor, e.document(), categoryId, p.amount().abs(), txId, null, documentIds, docCount);
            }

            if (p.kind() == Kind.CASH_WITHDRAWAL && p.amount().signum() < 0) {
                // a withdrawal moves money from the account to the cash box: mirror it as cash income
                int mirrored = jdbc.sql("""
                    INSERT INTO cash_operations (stable_key, import_id, operation_date, amount, category_id,
                        description, recorded_by_id, created_by_user_id)
                    VALUES (:key, :import, :date, :amount, :category, :description, :actor, :actor)
                    ON CONFLICT (stable_key) DO NOTHING
                    """)
                    .param("key", WITHDRAWAL_KEY_PREFIX + e.stableKey()).param("import", importId)
                    .param("date", p.booking()).param("amount", p.amount().negate()).param("category", categoryId)
                    .param("description", "Wypłata z rachunku do kasy (import)").param("actor", actor).update();
                cashCount.received++;
                cashCount.created += mirrored;
                cashCount.skipped += 1 - mirrored;
            }
        }

        for (int i = 0; i < cash.size(); i++) {
            CashEntry e = cash.get(i);
            PreparedCash p = cashPrepared.get(i);
            cashCount.received++;

            if (existingCashKeys.contains(e.stableKey())) {
                cashCount.skipped++;
                continue;
            }

            Long categoryId = p.categoryCode() == null ? null : categories.get(p.categoryCode()).id();
            long id = jdbc.sql("""
                INSERT INTO cash_operations (stable_key, import_id, operation_date, amount, category_id, description,
                    recorded_by_id, created_by_user_id)
                VALUES (:key, :import, :date, :amount, :category, :description, :actor, :actor)
                RETURNING id
                """)
                          .param("key", e.stableKey()).param("import", importId).param("date", p.date())
                          .param("amount", p.amount()).param("category", categoryId)
                          .param("description", e.description()).param("actor", actor)
                          .query(Long.class).single();
            cashCount.created++;

            if (e.document() != null) {
                link(actor, e.document(), categoryId, p.amount().abs(), null, id, documentIds, docCount);
            }
        }

        for (int i = 0; i < exemptions.size(); i++) {
            Long memberId = memberIds.get(exemptions.get(i).memberNumber());

            if (memberId == null) {
                unknown.add(exemptions.get(i).memberNumber());
            }

            for (List<YearMonth> range : ranges(exemptionMonths.get(i))) {
                exemptionCount.received++;

                if (memberId == null || !insertExemption(actor, memberId, range)) {
                    exemptionCount.skipped++;
                } else {
                    exemptionCount.created++;
                }
            }
        }

        LedgerHistoryReport.Dues dues = syncDues(header);
        int shifted = shiftedMembers(importId, explicit, memberIds);

        if (!already) {
            jdbc.sql("""
                UPDATE bank_statement_imports
                SET transactions_total = :total, transactions_new = :created, transactions_duplicate = :dup,
                    transactions_matched = :matched, transactions_unmatched = :unmatched,
                    transactions_outgoing = :out
                WHERE id = :id
                """)
                .param("total", txCount.received).param("created", txCount.created).param("dup", duplicates)
                .param("matched", matched).param("unmatched", unmatched).param("out", outgoing)
                .param("id", importId).update();
        }

        boolean apply = !dryRun;

        if (apply) {
            auditLog.record("fees :: ledger-history-import", new AuditPayload(Map.of(
                "importId", importId,
                "bankTransactions", (long) txCount.created,
                "cashOperations", (long) cashCount.created,
                "feePayments", (long) paymentCount.created,
                "exemptions", (long) exemptionCount.created,
                "duesCreated", (long) dues.created()), List.of(), null));
        } else {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        }

        return new LedgerHistoryReport(dryRun, apply, apply ? importId : null, already, List.of(), txCount.count(),
            cashCount.count(), paymentCount.count(), exemptionCount.count(), docCount.count(), statuses, dues, tariff,
            List.copyOf(unknown), unresolvedFee, unresolvedAmount.setScale(2).toPlainString(), amountByKind(bankPrepared), balance(bankPrepared), shifted);
    }

    /** Marks fee income whose payer(s) cannot be matched to a member; the text is a code-like constant, no names. */
    private static @Nullable String ledgerNote(@Nullable String note, boolean feeIncome, int named, int resolved) {
        String base = note == null || note.isBlank() ? null : note.strip();
        String marker = !feeIncome ? null
            : named == 0 ? "Import: brak numeru członka"
            : resolved == 0 ? "Import: składka od osoby już nienależącej"
            : resolved < named ? "Import: część kwoty od osoby już nienależącej" : null;

        return marker == null ? base : base == null ? marker : base + " | " + marker;
    }

    private static String months(Collection<YearMonth> months) {
        return String.join(",", months.stream().map(YearMonth::toString).toList());
    }

    /**
     * What the file expects to be covered: the person's share goes to the named months in order, at most the monthly
     * rate per month (less what is already placed there); the surplus stays credit, as in PaymentService.
     */
    private static void spread(Allocation a, BigDecimal rate, Map<YearMonth, BigDecimal> perMonth) {
        BigDecimal left = a.amount();

        for (YearMonth month : a.months()) {
            BigDecimal room = rate.subtract(perMonth.getOrDefault(month, BigDecimal.ZERO));
            BigDecimal take = left.min(room.max(BigDecimal.ZERO));

            if (take.signum() > 0) {
                perMonth.merge(month, take, BigDecimal::add);
                left = left.subtract(take);
            }
        }
    }

    private Map<String, Long> memberIds(Collection<String> numbers) {
        Map<String, Long> result = new HashMap<>();
        List<String> list = new ArrayList<>(numbers);

        for (int i = 0; i < list.size(); i += 500) {
            jdbc.sql("SELECT member_id, id FROM members WHERE member_id IN (:numbers)")
                .param("numbers", list.subList(i, Math.min(list.size(), i + 500)))
                .query((rs, n) -> result.put(rs.getString("member_id"), rs.getLong("id"))).list();
        }

        return result;
    }

    private Set<String> existingKeys(
        String table, @Nullable String scopeColumn, @Nullable String scopeValue, List<@Nullable String> keys
    ) {
        Set<String> found = new HashSet<>();
        List<String> list = keys.stream().filter(java.util.Objects::nonNull).toList();

        for (int i = 0; i < list.size(); i += 500) {
            var spec = jdbc.sql("SELECT stable_key FROM " + table + " WHERE stable_key IN (:keys)"
                    + (scopeColumn == null ? "" : " AND " + scopeColumn + " = :scope"))
                           .param("keys", list.subList(i, Math.min(list.size(), i + 500)));

            if (scopeColumn != null) {
                spec = spec.param("scope", scopeValue);
            }

            found.addAll(spec.query(String.class).list());
        }

        return found;
    }

    private long insertImport(
        long actor, LedgerHistoryImport request, String sha256, Header header, List<Prepared> bank
    ) {
        LocalDate from = bank.stream().map(Prepared::booking).min(LocalDate::compareTo).orElse(null);
        LocalDate to = bank.stream().map(Prepared::booking).max(LocalDate::compareTo).orElse(null);
        String name = request.source() == null || request.source().isBlank() ? "ledger-history"
            : request.source().strip();

        return jdbc.sql("""
            INSERT INTO bank_statement_imports (file_name, file_sha256, format, account_iban, currency, period_from,
                period_to, transactions_total, transactions_new, transactions_duplicate, transactions_matched,
                transactions_unmatched, transactions_outgoing, imported_by_id, created_by_user_id)
            VALUES (:name, :sha, 'LEDGER_HISTORY', :iban, 'PLN', :from, :to, 0, 0, 0, 0, 0, 0, :actor, :actor)
            RETURNING id
            """)
                   .param("name", name.length() > 255 ? name.substring(0, 255) : name).param("sha", sha256)
                   .param("iban", header.iban()).param("from", from).param("to", to).param("actor", actor)
                   .query(Long.class).single();
    }

    // ------------------------------------------------------------------ documents

    private void link(
        long actor, Document d, @Nullable Long categoryId, BigDecimal gross, @Nullable Long txId,
        @Nullable Long cashId, Map<String, Long> cache, Counter counter
    ) {
        counter.received++;
        String number = d.number().strip();
        Long id = cache.get(number);

        if (id == null) {
            id = jdbc.sql("SELECT id FROM accounting_documents WHERE source = 'IMPORT' AND number = :n LIMIT 1")
                     .param("n", number).query(Long.class).optional().orElse(null);
        }

        if (id == null) {
            id = jdbc.sql("""
                INSERT INTO accounting_documents (document_type, source, number, gross_amount, category_id,
                    created_by_user_id)
                VALUES (CAST(:type AS accounting_document_type), 'IMPORT', :number, :gross, :category, :actor)
                RETURNING id
                """)
                     .param("type", d.type()).param("number", number).param("gross", gross)
                     .param("category", categoryId).param("actor", actor).query(Long.class).single();
            counter.created++;
        } else {
            counter.skipped++;
        }

        cache.put(number, id);

        jdbc.sql("""
            INSERT INTO accounting_document_links (document_id, bank_transaction_id, cash_operation_id, amount,
                created_by_user_id)
            VALUES (:doc, :tx, :cash, :amount, :actor)
            ON CONFLICT DO NOTHING
            """)
            .param("doc", id).param("tx", txId).param("cash", cashId).param("amount", gross).param("actor", actor)
            .update();
    }

    // ------------------------------------------------------------------ tariff, exemptions, dues

    private LedgerHistoryReport.Tariff tariff(long actor, Header header) {
        Optional<Long> defaultTier = jdbc.sql("SELECT id FROM fee_tiers WHERE is_default").query(Long.class).optional();
        boolean tierCreated = false;
        long tierId;

        if (defaultTier.isPresent()) {
            tierId = defaultTier.get();
        } else {
            boolean standardExists = jdbc.sql("SELECT count(*) FROM fee_tiers WHERE code = 'STANDARD'")
                                         .query(Long.class).single() > 0;

            if (standardExists) {
                throw new RuleViolationException("LEDGER_DEFAULT_TIER_CONFLICT",
                    "There is no default tier but a tier STANDARD exists; make it the default first");
            }

            tierId = jdbc.sql("""
                INSERT INTO fee_tiers (code, name, is_default, active, created_by_user_id)
                VALUES ('STANDARD', 'Standardowa', TRUE, TRUE, :actor) RETURNING id
                """).param("actor", actor).query(Long.class).single();
            tierCreated = true;
        }

        String code = jdbc.sql("SELECT code FROM fee_tiers WHERE id = :id").param("id", tierId)
                          .query(String.class).single();

        Optional<BigDecimal> inForce = jdbc.sql("""
            SELECT monthly_amount FROM fee_tier_rates WHERE tier_id = :tier AND valid_from <= :from
            ORDER BY valid_from DESC LIMIT 1
            """).param("tier", tierId).param("from", header.rateFrom()).query(BigDecimal.class).optional();

        boolean rateCreated = false;
        BigDecimal rate = inForce.orElse(header.rate());

        if (inForce.isEmpty()) {
            jdbc.sql("""
                INSERT INTO fee_tier_rates (tier_id, monthly_amount, valid_from, resolution_reference,
                    created_by_user_id)
                VALUES (:tier, :amount, :from, :reference, :actor)
                """)
                .param("tier", tierId).param("amount", header.rate()).param("from", header.rateFrom())
                .param("reference", header.reference()).param("actor", actor).update();
            rateCreated = true;
        }

        return new LedgerHistoryReport.Tariff(code, tierCreated, rateCreated, rate.setScale(2).toPlainString());
    }

    private static List<List<YearMonth>> ranges(TreeSet<YearMonth> months) {
        List<List<YearMonth>> result = new ArrayList<>();
        List<YearMonth> current = null;

        for (YearMonth month : months) {
            if (current != null && current.getLast().plusMonths(1).equals(month)) {
                current.add(month);
            } else {
                current = new ArrayList<>();
                current.add(month);
                result.add(current);
            }
        }

        return result;
    }

    /** @return false when an exemption of this member already overlaps the range (nothing is added or changed) */
    private boolean insertExemption(long actor, long memberId, List<YearMonth> range) {
        LocalDate from = range.getFirst().atDay(1);
        LocalDate to = range.getLast().atDay(1);

        long overlapping = jdbc.sql("""
            SELECT count(*) FROM fee_adjustments
            WHERE member_id = :member AND kind = 'EXEMPTION'
              AND from_month <= :to AND (to_month IS NULL OR to_month >= :from)
            """).param("member", memberId).param("from", from).param("to", to).query(Long.class).single();

        if (overlapping > 0) {
            return false;
        }

        jdbc.sql("""
            INSERT INTO fee_adjustments (member_id, kind, from_month, to_month, reason_category, justification,
                granted_by_id, created_by_user_id)
            VALUES (:member, 'EXEMPTION', :from, :to, 'OTHER', :justification, :actor, :actor)
            """)
            .param("member", memberId).param("from", from).param("to", to)
            .param("justification", EXEMPTION_JUSTIFICATION).param("actor", actor).update();

        return true;
    }

    private LedgerHistoryReport.Dues syncDues(Header header) {
        int existingBefore = jdbc.sql("SELECT count(*) FROM fee_dues").query(Integer.class).single();

        List<Long> ids = jdbc.sql("""
            SELECT id FROM members
            WHERE membership_type = 'ORDINARY' AND status IN ('ACTIVE', 'SUSPENDED', 'REMOVED')
              AND member_since IS NOT NULL
            ORDER BY id
            """).query(Long.class).list();

        entityManager.flush();
        entityManager.clear();

        FeeContext context = synchronizer.context();
        DuesSynchronizer.Tally tally = new DuesSynchronizer.Tally();
        int admissionFirstDay = 0;
        int preCreated = 0;

        for (int i = 0; i < ids.size(); i += BATCH) {
            for (TMember member : members.findAllById(ids.subList(i, Math.min(ids.size(), i + BATCH)))) {
                if (member.getMemberSince().getDayOfMonth() == 1) {
                    admissionFirstDay++;
                } else if (header.rule() == StartRule.ADMISSION_MONTH
                    && admissionMonthDue(context, member, header.through())) {
                    preCreated++;
                }

                synchronizer.sync(context, member, header.through(), tally);
            }

            entityManager.flush();
            entityManager.clear();
        }

        int onFirst = header.rule() == StartRule.MONTH_AFTER_ADMISSION ? admissionFirstDay : 0;

        return new LedgerHistoryReport.Dues(tally.members, onFirst, tally.created + preCreated, tally.updated,
            tally.cancelled, existingBefore);
    }

    /**
     * The standard rule starts a mid-month admission one month later; ADMISSION_MONTH wants the admission month itself
     * billed too. The row is added in the same shape the synchronizer would create it, and only when missing.
     */
    private boolean admissionMonthDue(FeeContext context, TMember member, YearMonth through) {
        YearMonth month = YearMonth.from(member.getMemberSince());

        if (member.getMembershipType() != MembershipType.ORDINARY || month.isAfter(through)) {
            return false;
        }

        boolean owes = switch (member.getStatus()) {
            case ACTIVE, SUSPENDED -> true;
            case REMOVED -> member.getRemovedAt() != null && month.atDay(1).isBefore(member.getRemovedAt());
            default -> false;
        };

        if (!owes) {
            return false;
        }

        long existing = jdbc.sql("SELECT count(*) FROM fee_dues WHERE member_id = :m AND due_month = :d")
                            .param("m", member.getId()).param("d", month.atDay(1)).query(Long.class).single();

        if (existing > 0) {
            return false;
        }

        Optional<ResolvedFee> price = FeePricing.price(context,
            assignments.findByMemberIdOrderByValidFromAsc(member.getId()),
            adjustments.findByMemberIdOrderByFromMonthAscIdAsc(member.getId()), month);

        if (price.isEmpty() || price.get().exempt() || price.get().amount().signum() <= 0) {
            return false;
        }

        jdbc.sql("""
            INSERT INTO fee_dues (member_id, due_month, amount, tier_id, status)
            VALUES (:m, :d, :amount, :tier, 'OPEN')
            """)
            .param("m", member.getId()).param("d", month.atDay(1)).param("amount", price.get().amount())
            .param("tier", price.get().tierId()).update();

        return true;
    }

    // ------------------------------------------------------------------ diagnostics

    /**
     * The file names the months each payment covers; the system allocates oldest-first. Counts the members whose
     * per-month coverage by this import's payments differs from what the file says (information, not an error).
     */
    private int shiftedMembers(long importId, Map<String, Map<YearMonth, BigDecimal>> explicit,
                               Map<String, Long> memberIds) {
        if (explicit.isEmpty()) {
            return 0;
        }

        Map<Long, Map<YearMonth, BigDecimal>> actual = new HashMap<>();

        jdbc.sql("""
            SELECT d.member_id, d.due_month, SUM(a.amount) AS total
            FROM fee_payment_allocations a
                JOIN fee_dues d ON d.id = a.due_id
                JOIN fee_payments p ON p.id = a.payment_id
                JOIN bank_transactions t ON t.id = p.bank_transaction_id
            WHERE t.import_id = :import AND p.reversed_at IS NULL
            GROUP BY d.member_id, d.due_month
            """).param("import", importId).query((rs, n) -> {
            actual.computeIfAbsent(rs.getLong("member_id"), k -> new TreeMap<>())
                  .put(YearMonth.from(rs.getDate("due_month").toLocalDate()), rs.getBigDecimal("total"));
            return 0;
        }).list();

        int shifted = 0;

        for (var entry : explicit.entrySet()) {
            Map<YearMonth, BigDecimal> mine = actual.getOrDefault(memberIds.get(entry.getKey()), Map.of());
            Map<YearMonth, BigDecimal> wanted = new TreeMap<>(entry.getValue());
            wanted.values().removeIf(v -> v.signum() == 0);

            boolean same = wanted.size() == mine.size();

            for (var month : wanted.entrySet()) {
                BigDecimal got = mine.get(month.getKey());
                same = same && got != null && got.compareTo(month.getValue()) == 0;
            }

            if (!same) {
                shifted++;
            }
        }

        return shifted;
    }

    private static Map<String, String> amountByKind(List<Prepared> bank) {
        Map<Kind, BigDecimal> sums = new EnumMap<>(Kind.class);
        bank.forEach(p -> sums.merge(p.kind(), p.amount(), BigDecimal::add));

        Map<String, String> result = new LinkedHashMap<>();
        sums.forEach((k, v) -> result.put(k.name(), v.setScale(2).toPlainString()));

        return result;
    }

    /** Walks the rows in file order: every row with a balance must equal the previous balance plus its amount. */
    private static LedgerHistoryReport.Balance balance(List<Prepared> bank) {
        BigDecimal previous = null;
        BigDecimal implied = null;
        BigDecimal last = null;
        int breaks = 0;
        List<Integer> first = new ArrayList<>();

        for (int i = 0; i < bank.size(); i++) {
            Prepared p = bank.get(i);

            if (implied != null) {
                implied = implied.add(p.amount());
            }

            if (p.balanceAfter() == null) {
                continue;
            }

            if (previous != null && previous.add(p.amount()).compareTo(p.balanceAfter()) != 0) {
                breaks++;

                if (first.size() < 10) {
                    first.add(i);
                }
            }

            if (implied == null) {
                implied = p.balanceAfter();
            }

            previous = p.balanceAfter();
            last = p.balanceAfter();
        }

        return new LedgerHistoryReport.Balance(last == null ? null : last.toPlainString(),
            implied == null ? null : implied.toPlainString(), breaks, first);
    }
}
