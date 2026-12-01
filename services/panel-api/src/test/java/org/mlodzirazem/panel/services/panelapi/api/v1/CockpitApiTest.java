/*
 * Copyright (C) 2026 Stowarzyszenie Młodzi Razem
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

package org.mlodzirazem.panel.services.panelapi.api.v1;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/** The finance cockpit on invented data: aggregations, scopes and dashboards. */
class CockpitApiTest extends ApiTestSupport {
    private static final LocalDate TODAY = LocalDate.now(Clock.systemUTC());
    private static final LocalDate THIS_MONTH = TODAY.withDayOfMonth(1);
    private static final LocalDate LAST_MONTH = THIS_MONTH.minusMonths(1);
    private static final LocalDate TWO_MONTHS_AGO = THIS_MONTH.minusMonths(2);

    private TMember treasurer;
    private TMember secretary;
    private TMember coordinator;
    private TMember plain;
    private TMember payer;
    private TMember other;
    private long importId;
    private int sequence;

    @BeforeEach
    void people() {
        treasurer = linked(newMember("Kok", "Treasurer", "slaskie"));
        grant(treasurer, body("national-board"), "TREASURER");
        secretary = linked(newMember("Kok", "Secretary", "slaskie"));
        grant(secretary, body("national-board"), "SECRETARY");
        coordinator = linked(newMember("Kok", "Coordinator", "mazowieckie"));
        grant(coordinator, board("mazowieckie"), "COORDINATOR");
        plain = linked(newMember("Kok", "Plain", "mazowieckie"));
        payer = newMember("Kok", "Payer", "mazowieckie");
        other = newMember("Kok", "Other", "slaskie");
        jdbc.update("INSERT INTO bank_statement_imports (file_name, file_sha256, format, account_iban, currency, "
            + "transactions_total, transactions_new, transactions_duplicate, transactions_matched, "
            + "transactions_unmatched, transactions_outgoing, imported_by_id) VALUES ('t', repeat('a', 64), "
            + "'LEDGER_HISTORY', 'PL00TEST', 'PLN', 0, 0, 0, 0, 0, 0, ?)", treasurer.getId());
        importId = jdbc.queryForObject("SELECT id FROM bank_statement_imports", Long.class);
    }

    // ---------------------------------------------------------------- data builders

    private Long category(String code) {
        return code == null ? null : jdbc.queryForObject("SELECT id FROM finance_categories WHERE code = ?",
            Long.class, code);
    }

    private long bank(LocalDate day, String amount, String categoryCode, String counterparty) {
        sequence++;
        boolean out = amount.startsWith("-");
        jdbc.update("INSERT INTO bank_transactions (import_id, account_iban, stable_key, booking_date, amount, "
            + "currency, counterparty_name, title, status, category_id) VALUES (?, 'PL00TEST', ?, ?, ?::numeric, "
            + "'PLN', ?, 'test', ?::bank_transaction_status, ?)", importId, "k" + sequence, day, amount,
            counterparty, out ? "OUTGOING" : "UNMATCHED", category(categoryCode));
        return jdbc.queryForObject("SELECT id FROM bank_transactions WHERE stable_key = ?", Long.class, "k" + sequence);
    }

    private long cash(LocalDate day, String amount, String categoryCode, String description) {
        sequence++;
        jdbc.update("INSERT INTO cash_operations (stable_key, operation_date, amount, category_id, description, "
            + "recorded_by_id) VALUES (?, ?, ?::numeric, ?, ?, ?)", "c" + sequence, day, amount,
            category(categoryCode), description, treasurer.getId());
        return jdbc.queryForObject("SELECT id FROM cash_operations WHERE stable_key = ?", Long.class, "c" + sequence);
    }

    private long document(String source, String number, LocalDate issued, String gross) {
        jdbc.update("INSERT INTO accounting_documents (document_type, source, number, issue_date, gross_amount, "
            + "ksef_number) VALUES ('INVOICE', ?::accounting_document_source, ?, ?, ?::numeric, ?)", source, number,
            issued, gross, source.equals("KSEF") ? "KSEF-" + number : null);
        return jdbc.queryForObject("SELECT id FROM accounting_documents WHERE number = ?", Long.class, number);
    }

    /** Invented ledger of last month: 150 in, 107 out (the 200 withdrawal is a transfer), bank -105, cash +148. */
    private void ledger() {
        bank(LAST_MONTH.plusDays(1), "100.00", "SKLADKA", "Wplacajacy A");
        bank(LAST_MONTH.plusDays(2), "50.00", "DAROWIZNA", "Wplacajacy B");
        long office = bank(LAST_MONTH.plusDays(3), "-30.00", "BIURO", "Papier Sp. z o.o.");
        bank(LAST_MONTH.plusDays(4), "-20.00", "JEDZENIE", "Piekarnia");
        bank(LAST_MONTH.plusDays(5), "-200.00", "WYPLATA_GOTOWKI", "Bankomat");
        bank(LAST_MONTH.plusDays(6), "-5.00", "OPLATY_PROWIZJE", "Bank");
        cash(LAST_MONTH.plusDays(5), "200.00", "WYPLATA_GOTOWKI", "Wplata do kasy");
        cash(LAST_MONTH.plusDays(7), "-40.00", "DRUK", "Ulotki");
        cash(LAST_MONTH.plusDays(8), "-12.00", null, "Drobne");
        long invoice = document("MANUAL", "FV-1", LAST_MONTH.plusDays(3), "30.00");
        jdbc.update("INSERT INTO accounting_document_links (document_id, bank_transaction_id) VALUES (?, ?)",
            invoice, office);
        document("KSEF", "FV-2", LAST_MONTH.plusDays(3), "99.00");
    }

    private long due(TMember member, LocalDate month, String status, String paid) {
        jdbc.update("INSERT INTO fee_tiers (code, name, is_default) SELECT 'standard', 'Standardowa', TRUE "
            + "WHERE NOT EXISTS (SELECT 1 FROM fee_tiers)");
        jdbc.update("INSERT INTO fee_dues (member_id, due_month, amount, tier_id, status) "
            + "SELECT ?, ?, 30, id, ?::fee_due_status FROM fee_tiers LIMIT 1", member.getId(), month, status);
        long dueId = jdbc.queryForObject("SELECT id FROM fee_dues WHERE member_id = ? AND due_month = ?", Long.class,
            member.getId(), month);

        if (paid != null) {
            jdbc.update("INSERT INTO fee_payments (member_id, amount, paid_on, source, recorded_by_id) "
                + "VALUES (?, ?::numeric, ?, 'CASH', ?)", member.getId(), paid, month, treasurer.getId());
            long paymentId = jdbc.queryForObject("SELECT MAX(id) FROM fee_payments", Long.class);
            jdbc.update("INSERT INTO fee_payment_allocations (payment_id, due_id, amount) VALUES (?, ?, ?::numeric)",
                paymentId, dueId, paid);
        }

        return dueId;
    }

    /** Payer owes 3 months (one paid), the other member one month. */
    private void fees() {
        due(payer, TWO_MONTHS_AGO, "OPEN", null);
        due(payer, LAST_MONTH, "PAID", "30.00");
        due(payer, THIS_MONTH, "OPEN", null);
        due(other, LAST_MONTH, "OPEN", null);
    }

    private JsonNode data(TMember as, String path) {
        Res res = get(as, "/finance/cockpit/data/" + path);
        assertThat(res.status()).as(path + " " + res.body()).isEqualTo(200);
        return res.body();
    }

    private static List<String> texts(JsonNode array, String field) {
        List<String> result = new ArrayList<>();
        StreamSupport.stream(array.spliterator(), false).forEach(n -> result.add(n.path(field).asString()));
        return result;
    }

    // ---------------------------------------------------------------- ledger figures

    @Test
    void statsSumTheLedgerAndCompareWithThePreviousPeriod() {
        ledger();

        JsonNode balance = data(treasurer, "stat?metric=BALANCE&range=LAST_3_MONTHS");
        assertThat(balance.path("unit").asString()).isEqualTo("MONEY");
        assertThat(balance.path("value").asString()).isEqualTo("43.00");
        assertThat(balance.path("previous").asString()).isEqualTo("0.00");
        assertThat(balance.path("change").asString()).isEqualTo("43.00");

        assertThat(data(treasurer, "stat?metric=INCOME&range=LAST_3_MONTHS").path("value").asString())
            .isEqualTo("150.00");
        assertThat(data(treasurer, "stat?metric=EXPENSE&range=LAST_3_MONTHS").path("value").asString())
            .isEqualTo("107.00");
        assertThat(data(treasurer, "stat?metric=NET&range=LAST_3_MONTHS").path("value").asString())
            .isEqualTo("43.00");
        assertThat(data(treasurer, "stat?metric=INCOME&range=PREVIOUS_YEAR").path("value").asString())
            .isEqualTo(LAST_MONTH.getYear() == TODAY.getYear() - 1 ? "150.00" : "0.00");
        assertThat(data(treasurer, "stat?metric=MISSING_DOCUMENTS&range=LAST_3_MONTHS").path("value").asString())
            .isEqualTo("3");
        assertThat(data(treasurer, "stat?metric=KSEF_DOCUMENTS&range=LAST_3_MONTHS").path("value").asString())
            .isEqualTo("1");
    }

    @Test
    void balanceSeriesRunsThroughTheBucketsAndSplitsBankFromCash() {
        ledger();

        JsonNode total = data(treasurer, "timeseries?series=BALANCE&range=LAST_3_MONTHS&granularity=MONTH");
        assertThat(texts(total.path("points"), "value")).containsExactly("0.00", "43.00", "43.00");
        assertThat(texts(total.path("points"), "period")).containsExactly(TWO_MONTHS_AGO.toString(),
            LAST_MONTH.toString(), THIS_MONTH.toString());

        JsonNode bank = data(treasurer, "timeseries?series=BANK_BALANCE&range=LAST_3_MONTHS");
        assertThat(texts(bank.path("points"), "value")).containsExactly("0.00", "-105.00", "-105.00");

        JsonNode years = data(treasurer, "timeseries?series=BALANCE&range=ALL&granularity=YEAR");
        assertThat(years.path("points").get(years.path("points").size() - 1).path("value").asString())
            .isEqualTo("43.00");
    }

    @Test
    void incomeAndExpenseSeriesLeaveOutTheCashTransfer() {
        ledger();

        JsonNode income = data(treasurer, "timeseries?series=INCOME&range=LAST_3_MONTHS");
        assertThat(texts(income.path("points"), "value")).containsExactly("0.00", "150.00", "0.00");
        JsonNode expense = data(treasurer, "timeseries?series=EXPENSE&range=LAST_3_MONTHS");
        assertThat(texts(expense.path("points"), "value")).containsExactly("0.00", "107.00", "0.00");

        Long office = category("BIURO");
        JsonNode filtered = data(treasurer, "timeseries?series=EXPENSE&range=LAST_3_MONTHS&categoryIds=" + office);
        assertThat(texts(filtered.path("points"), "value")).containsExactly("0.00", "30.00", "0.00");

        JsonNode quarter = data(treasurer, "timeseries?series=NET&range=LAST_6_MONTHS&granularity=QUARTER");
        assertThat(quarter.path("points").size()).isBetween(2, 3);
    }

    @Test
    void expensesByCategoryGroupTheRestAndNameTheUncategorised() {
        ledger();

        JsonNode all = data(treasurer, "byCategory?range=LAST_3_MONTHS&limit=20");
        assertThat(all.path("total").asString()).isEqualTo("107.00");
        assertThat(texts(all.path("items"), "code")).containsExactly("DRUK", "BIURO", "JEDZENIE", "UNCATEGORIZED",
            "OPLATY_PROWIZJE");
        assertThat(all.path("items").get(0).path("share").asString()).isEqualTo("37.4");

        JsonNode top = data(treasurer, "byCategory?range=LAST_3_MONTHS&limit=3");
        assertThat(texts(top.path("items"), "code")).containsExactly("DRUK", "BIURO", "JEDZENIE", "OTHERS");
        assertThat(top.path("items").get(3).path("amount").asString()).isEqualTo("17.00");

        JsonNode income = data(treasurer, "byCategory?direction=INCOME&range=LAST_3_MONTHS");
        assertThat(texts(income.path("items"), "code")).containsExactly("SKLADKA", "DAROWIZNA");
    }

    @Test
    void tablesListTheLargestExpensesAndTheDocuments() {
        ledger();

        JsonNode largest = data(treasurer, "table?dataset=LARGEST_EXPENSES&range=LAST_3_MONTHS&limit=3");
        assertThat(texts(largest.path("rows"), "amount")).containsExactly("40.00", "30.00", "20.00");
        assertThat(largest.path("rows").get(1).path("hasDocument").asBoolean()).isTrue();
        assertThat(largest.path("rows").get(0).path("hasDocument").asBoolean()).isFalse();
        assertThat(texts(largest.path("columns"), "key")).contains("date", "amount", "hasDocument");

        JsonNode ksef = data(treasurer, "table?dataset=DOCUMENTS&range=LAST_3_MONTHS&source=KSEF");
        assertThat(texts(ksef.path("rows"), "number")).containsExactly("FV-2");
        assertThat(ksef.path("rows").get(0).path("linked").asBoolean()).isFalse();

        JsonNode docs = data(treasurer, "table?dataset=DOCUMENTS&range=LAST_3_MONTHS");
        assertThat(docs.path("rows").size()).isEqualTo(2);
    }

    @Test
    void expensesWithoutADocumentSkipBankChargesAndTheTransfer() {
        ledger();

        JsonNode missing = data(treasurer, "documentsMissing?range=LAST_3_MONTHS&limit=5");
        assertThat(missing.path("count").asInt()).isEqualTo(3);
        assertThat(missing.path("total").asString()).isEqualTo("72.00");
        assertThat(texts(missing.path("items"), "amount")).containsExactly("40.00", "20.00", "12.00");
        assertThat(texts(missing.path("items"), "kind")).containsExactly("CASH", "BANK", "CASH");

        assertThat(data(treasurer, "documentsMissing?range=LAST_3_MONTHS&limit=3&categoryIds=" + category("JEDZENIE"))
            .path("count").asInt()).isEqualTo(1);
    }

    @Test
    void reversedCashOperationsDoNotCount() {
        ledger();
        jdbc.update("UPDATE cash_operations SET reversed_at = now(), reversed_by_id = ?, reversal_reason = 'pomylka' "
            + "WHERE description = 'Ulotki'", treasurer.getId());

        assertThat(data(treasurer, "stat?metric=EXPENSE&range=LAST_3_MONTHS").path("value").asString())
            .isEqualTo("67.00");
        assertThat(data(treasurer, "stat?metric=BALANCE&range=LAST_3_MONTHS").path("value").asString())
            .isEqualTo("83.00");
    }

    @Test
    void anEmptyLedgerYieldsZerosNotErrors() {
        assertThat(data(treasurer, "stat?metric=BALANCE").path("value").asString()).isEqualTo("0.00");
        assertThat(data(treasurer, "timeseries?series=BALANCE&range=ALL").path("points").size()).isEqualTo(1);
        assertThat(data(treasurer, "byCategory").path("items").size()).isZero();
        assertThat(data(treasurer, "documentsMissing").path("count").asInt()).isZero();
        assertThat(data(treasurer, "collection").path("rate").isNull()).isTrue();
    }

    @Test
    void explicitDatesOverrideTheRange() {
        ledger();

        JsonNode narrow = data(treasurer, "stat?metric=INCOME&from=" + LAST_MONTH.plusDays(2) + "&to="
            + LAST_MONTH.plusDays(2));
        assertThat(narrow.path("value").asString()).isEqualTo("50.00");
        assertThat(get(treasurer, "/finance/cockpit/data/stat?metric=INCOME&from=2026-13-01").status())
            .isEqualTo(400);
        assertThat(get(treasurer, "/finance/cockpit/data/stat?metric=INCOME&from=2026-05-01&to=2026-04-01")
            .code()).isEqualTo("INVALID_RANGE");
    }

    // ---------------------------------------------------------------- fees

    @Test
    void collectionComparesWhatWasDueWithWhatWasPaid() {
        fees();

        JsonNode collection = data(treasurer, "collection?range=LAST_3_MONTHS&granularity=MONTH");
        assertThat(collection.path("expected").asString()).isEqualTo("120.00");
        assertThat(collection.path("collected").asString()).isEqualTo("30.00");
        assertThat(collection.path("rate").asString()).isEqualTo("25.0");
        assertThat(texts(collection.path("points"), "expected")).containsExactly("30.00", "60.00", "30.00");
        assertThat(texts(collection.path("points"), "rate")).containsExactly("0.0", "50.0", "0.0");

        assertThat(data(treasurer, "stat?metric=COLLECTION_RATE&range=LAST_3_MONTHS").path("value").asString())
            .isEqualTo("25.0");
    }

    @Test
    void arrearsAreGroupedPerDistrictAndSkipRunningDeferrals() {
        fees();

        JsonNode arrears = data(treasurer, "arrearsByDistrict?limit=5");
        assertThat(arrears.path("total").asString()).isEqualTo("60.00");
        assertThat(texts(arrears.path("items"), "amount")).containsExactly("30.00", "30.00");
        assertThat(arrears.path("items").get(0).path("members").asInt()).isEqualTo(1);
        assertThat(data(treasurer, "stat?metric=ARREARS_AMOUNT").path("value").asString()).isEqualTo("60.00");

        jdbc.update("INSERT INTO fee_adjustments (member_id, kind, from_month, reason_category, justification, "
            + "granted_by_id) VALUES (?, 'DEFERRAL', ?, 'HEALTH', 'x', ?)", other.getId(), LAST_MONTH,
            treasurer.getId());
        assertThat(data(treasurer, "arrearsByDistrict").path("total").asString()).isEqualTo("30.00");

        jdbc.update("UPDATE members SET status = 'REMOVED' WHERE id = ?", payer.getId());
        assertThat(data(treasurer, "arrearsByDistrict").path("total").asString()).isEqualTo("0.00");
    }

    // ---------------------------------------------------------------- permissions

    @Test
    void aDistrictReaderSeesOnlyTheFeesOfTheirDistrictAndNoLedger() {
        ledger();
        fees();

        JsonNode arrears = data(coordinator, "arrearsByDistrict");
        assertThat(arrears.path("total").asString()).isEqualTo("30.00");
        assertThat(arrears.path("items").size()).isEqualTo(1);

        JsonNode collection = data(coordinator, "collection?range=LAST_3_MONTHS");
        assertThat(collection.path("expected").asString()).isEqualTo("90.00");

        long slaskie = district("slaskie").getId();
        assertThat(get(coordinator, "/finance/cockpit/data/collection?districtId=" + slaskie).status()).isEqualTo(403);
        assertThat(get(coordinator, "/finance/cockpit/data/stat?metric=BALANCE").status()).isEqualTo(403);
        assertThat(get(coordinator, "/finance/cockpit/data/timeseries?series=BALANCE").status()).isEqualTo(403);
        assertThat(get(coordinator, "/finance/cockpit/data/documentsMissing").status()).isEqualTo(403);
        assertThat(get(coordinator, "/finance/cockpit/data/table?dataset=LARGEST_EXPENSES").status()).isEqualTo(403);
        assertThat(data(coordinator, "stat?metric=ARREARS_AMOUNT").path("value").asString()).isEqualTo("30.00");

        long mazowieckie = district("mazowieckie").getId();
        assertThat(data(treasurer, "collection?range=LAST_3_MONTHS&districtId=" + mazowieckie).path("expected")
            .asString()).isEqualTo("90.00");
    }

    @Test
    void withoutFeesReadNothingIsServed() {
        assertThat(get(plain, "/finance/cockpit/catalog").status()).isEqualTo(403);
        assertThat(get(plain, "/finance/cockpit/dashboards").status()).isEqualTo(403);
        assertThat(get(plain, "/finance/cockpit/data/collection").status()).isEqualTo(403);
        assertThat(call(org.springframework.http.HttpMethod.GET, "/finance/cockpit/catalog", null, null).status())
            .isEqualTo(401);
    }

    @Test
    void widgetParametersAreValidatedOnRead() {
        assertThat(get(treasurer, "/finance/cockpit/data/gauge").code()).isEqualTo("TILE_WIDGET_UNKNOWN");
        assertThat(get(treasurer, "/finance/cockpit/data/stat").code()).isEqualTo("TILE_PARAM_REQUIRED");
        assertThat(get(treasurer, "/finance/cockpit/data/stat?metric=X").code()).isEqualTo("TILE_PARAM_INVALID");
        assertThat(get(treasurer, "/finance/cockpit/data/stat?metric=BALANCE&evil=1").code())
            .isEqualTo("TILE_PARAM_UNKNOWN");
    }

    @Test
    void theCatalogListsWidgetsRangesAndCategories() {
        Res res = get(treasurer, "/finance/cockpit/catalog");

        assertThat(res.status()).isEqualTo(200);
        assertThat(texts(res.body().path("widgets"), "type")).containsExactly("stat", "timeseries", "byCategory",
            "table", "collection", "arrearsByDistrict", "documentsMissing");
        assertThat(res.body().path("gridColumns").asInt()).isEqualTo(12);
        assertThat(texts(res.body().path("categories"), "code")).contains("SKLADKA", "BIURO");
        assertThat(res.body().path("ranges").size()).isEqualTo(7);
    }

    @Test
    void aDistrictReaderGetsTheFeeWidgetsOnlyAndNoLedgerCategories() {
        Res res = get(coordinator, "/finance/cockpit/catalog");

        assertThat(res.status()).isEqualTo(200);
        assertThat(texts(res.body().path("widgets"), "type")).containsExactly("stat", "collection",
            "arrearsByDistrict");
        assertThat(res.body().path("categories").size()).isZero();
        assertThat(res.body().path("ranges").size()).isEqualTo(7);

        List<String> metrics = new ArrayList<>();
        for (JsonNode param : res.body().path("widgets").get(0).path("params")) {
            if (param.path("name").asString().equals("metric")) {
                param.path("values").forEach(v -> metrics.add(v.asString()));
            }
        }
        assertThat(metrics).containsExactly("COLLECTION_RATE", "ARREARS_AMOUNT");
    }

    // ---------------------------------------------------------------- dashboards

    private static Map<String, Object> tile(String id, String widget, Map<String, Object> params, int x, int y, int w,
                                            int h) {
        return Map.of("id", id, "widget", widget, "title", "Kafel " + id, "params", params, "x", x, "y", y, "w", w,
            "h", h);
    }

    private static List<Map<String, Object>> layout() {
        return List.of(
            tile("a", "stat", Map.of("metric", "BALANCE"), 0, 0, 3, 2),
            tile("b", "byCategory", Map.of("limit", 5, "categoryIds", List.of(2, 1)), 3, 0, 6, 4));
    }

    private long createPrivate(TMember as, String name) {
        Res res = post(as, "/finance/cockpit/dashboards", Map.of("name", name, "layout", layout()));
        assertThat(res.status()).as(res.body().toString()).isEqualTo(201);
        return res.body().path("id").asLong();
    }

    private long idOf(TMember reader, String name) {
        for (JsonNode d : get(reader, "/finance/cockpit/dashboards").body()) {
            if (d.path("name").asString().equals(name)) {
                return d.path("id").asLong();
            }
        }

        throw new AssertionError("No dashboard '" + name + "' for " + reader.getDomainEmail());
    }

    /** Requests the data of every tile of a layout as the given reader. */
    private void answersEveryTile(TMember reader, JsonNode tiles) {
        for (JsonNode tile : tiles) {
            StringBuilder query = new StringBuilder();
            tile.path("params").properties().forEach(e -> query.append(query.isEmpty() ? '?' : '&')
                                                               .append(e.getKey()).append('=')
                                                               .append(e.getValue().asString()));
            Res res = get(reader, "/finance/cockpit/data/" + tile.path("widget").asString() + query);
            assertThat(res.status()).as(tile.path("id").asString() + " " + res.body()).isEqualTo(200);
        }
    }

    @Test
    void theDefaultSharedDashboardExistsForEveryGlobalReader() {
        for (TMember reader : List.of(treasurer, secretary)) {
            Res res = get(reader, "/finance/cockpit/dashboards");
            assertThat(res.status()).isEqualTo(200);
            JsonNode first = res.body().get(0);
            assertThat(first.path("name").asString()).isEqualTo("Skarbnik ZK");
            assertThat(first.path("shared").asBoolean()).isTrue();
            assertThat(first.path("defaultDashboard").asBoolean()).isTrue();
            assertThat(first.path("layout").size()).isZero();
        }

        long id = idOf(secretary, "Skarbnik ZK");
        Res full = get(secretary, "/finance/cockpit/dashboards/" + id);
        assertThat(full.body().path("layout").size()).isEqualTo(10);
        assertThat(full.body().path("editable").asBoolean()).isFalse();
        assertThat(get(treasurer, "/finance/cockpit/dashboards/" + id).body().path("editable").asBoolean()).isTrue();
    }

    @Test
    void aDistrictReaderGetsTheDistrictDashboardAndNoLedgerDashboard() {
        ledger();
        fees();

        Res list = get(coordinator, "/finance/cockpit/dashboards");
        assertThat(texts(list.body(), "name")).containsExactly("Okręg — składki");
        assertThat(list.body().get(0).path("shared").asBoolean()).isTrue();
        assertThat(list.body().get(0).path("defaultDashboard").asBoolean()).isTrue();

        long id = idOf(coordinator, "Okręg — składki");
        Res full = get(coordinator, "/finance/cockpit/dashboards/" + id);
        assertThat(full.status()).isEqualTo(200);
        assertThat(full.body().path("defaultDashboard").asBoolean()).isTrue();
        assertThat(full.body().path("layout").size()).isEqualTo(4);
        answersEveryTile(coordinator, full.body().path("layout"));

        assertThat(get(coordinator, "/finance/cockpit/dashboards/" + idOf(treasurer, "Skarbnik ZK")).status())
            .isEqualTo(404);
        assertThat(get(treasurer, "/finance/cockpit/dashboards").body().get(0).path("name").asString())
            .isEqualTo("Skarbnik ZK");
        assertThat(texts(get(treasurer, "/finance/cockpit/dashboards").body(), "name"))
            .containsExactly("Skarbnik ZK", "Okręg — składki");
    }

    @Test
    void aDistrictReaderCannotOpenOrChangeTheLedgerDashboard() {
        long skarbnik = idOf(treasurer, "Skarbnik ZK");

        assertThat(get(coordinator, "/finance/cockpit/dashboards/" + skarbnik).status()).isEqualTo(404);
        assertThat(delete(coordinator, "/finance/cockpit/dashboards/" + skarbnik).status()).isEqualTo(404);
        assertThat(post(coordinator, "/finance/cockpit/dashboards/" + skarbnik + "/duplicate",
            Map.of("name", "Kopia")).status()).isEqualTo(404);
    }

    @Test
    void everyTileOfTheDefaultDashboardPassesTheValidatorAndAnswers() {
        ledger();
        fees();
        long id = get(treasurer, "/finance/cockpit/dashboards").body().get(0).path("id").asLong();
        JsonNode tiles = get(treasurer, "/finance/cockpit/dashboards/" + id).body().path("layout");

        for (JsonNode tile : tiles) {
            StringBuilder query = new StringBuilder();
            tile.path("params").properties().forEach(e -> query.append(query.isEmpty() ? '?' : '&')
                                                               .append(e.getKey()).append('=')
                                                               .append(e.getValue().asString()));
            Res res = get(treasurer, "/finance/cockpit/data/" + tile.path("widget").asString() + query);
            assertThat(res.status()).as(tile.path("id").asString() + " " + res.body()).isEqualTo(200);
        }

        Res copy = post(treasurer, "/finance/cockpit/dashboards/" + id + "/duplicate", Map.of("name", "Kopia"));
        assertThat(copy.status()).isEqualTo(201);
        assertThat(copy.body().path("layout").size()).isEqualTo(10);
    }

    @Test
    void aDistrictReaderSavesOnlyFeeTilesOfTheirOwnDistrict() {
        long slaskie = district("slaskie").getId();
        long mazowieckie = district("mazowieckie").getId();

        for (Map<String, Object> ledgerTile : List.of(
            tile("a", "stat", Map.of("metric", "BALANCE"), 0, 0, 3, 2),
            tile("b", "stat", Map.of("metric", "NET"), 0, 0, 3, 2),
            tile("c", "table", Map.of("dataset", "LARGEST_EXPENSES"), 0, 0, 6, 4),
            tile("d", "documentsMissing", Map.of(), 0, 0, 6, 4),
            tile("e", "collection", Map.of("districtId", slaskie), 0, 0, 6, 4))) {
            Res res = post(coordinator, "/finance/cockpit/dashboards", Map.of("name", "Ksiega",
                "layout", List.of(ledgerTile)));
            assertThat(res.status()).isEqualTo(400);
            assertThat(res.code()).isEqualTo("TILE_NOT_IN_SCOPE");
        }

        Res own = post(coordinator, "/finance/cockpit/dashboards", Map.of("name", "Okregowy", "layout", List.of(
            tile("a", "stat", Map.of("metric", "COLLECTION_RATE"), 0, 0, 3, 2),
            tile("b", "collection", Map.of("districtId", mazowieckie), 0, 2, 6, 4))));
        assertThat(own.status()).isEqualTo(201);

        long id = own.body().path("id").asLong();
        Res changed = call(org.springframework.http.HttpMethod.PATCH, "/finance/cockpit/dashboards/" + id,
            token(sub(coordinator), coordinator.getDomainEmail()), Map.of("layout", List.of(
                tile("a", "stat", Map.of("metric", "BALANCE"), 0, 0, 3, 2))));
        assertThat(changed.status()).isEqualTo(400);
        assertThat(changed.code()).isEqualTo("TILE_NOT_IN_SCOPE");
        assertThat(get(coordinator, "/finance/cockpit/dashboards/" + id).body().path("layout").size()).isEqualTo(2);

        assertThat(post(treasurer, "/finance/cockpit/dashboards", Map.of("name", "Ksiega", "layout", List.of(
            tile("a", "stat", Map.of("metric", "BALANCE"), 0, 0, 3, 2)))).status()).isEqualTo(201);
    }

    @Test
    void privateDashboardsBelongToTheirOwnerOnly() {
        long mine = createPrivate(secretary, "Moj pulpit");

        Res created = get(secretary, "/finance/cockpit/dashboards/" + mine);
        assertThat(created.body().path("ownedByViewer").asBoolean()).isTrue();
        assertThat(created.body().path("editable").asBoolean()).isTrue();
        assertThat(created.body().path("shared").asBoolean()).isFalse();
        assertThat(created.body().path("layout").get(1).path("params").path("categoryIds").asString())
            .isEqualTo("1,2");
        assertThat(texts(get(treasurer, "/finance/cockpit/dashboards").body(), "name")).doesNotContain("Moj pulpit");
        assertThat(get(treasurer, "/finance/cockpit/dashboards/" + mine).status()).isEqualTo(404);
        assertThat(call(org.springframework.http.HttpMethod.PATCH, "/finance/cockpit/dashboards/" + mine,
            token(sub(treasurer), treasurer.getDomainEmail()), Map.of("name", "x")).status()).isEqualTo(404);
        assertThat(delete(treasurer, "/finance/cockpit/dashboards/" + mine).status()).isEqualTo(404);
        assertThat(auditCount("finance :: dashboard-create")).isEqualTo(1);
    }

    @Test
    void ownersRenameReplaceAndDelete() {
        long id = createPrivate(secretary, "Stary");
        String token = token(sub(secretary), secretary.getDomainEmail());

        Res renamed = call(org.springframework.http.HttpMethod.PATCH, "/finance/cockpit/dashboards/" + id, token,
            Map.of("name", "Nowy"));
        assertThat(renamed.status()).isEqualTo(200);
        assertThat(renamed.body().path("name").asString()).isEqualTo("Nowy");
        assertThat(renamed.body().path("layout").size()).isEqualTo(2);

        Res replaced = call(org.springframework.http.HttpMethod.PATCH, "/finance/cockpit/dashboards/" + id, token,
            Map.of("layout", List.of(tile("z", "collection", Map.of("range", "THIS_YEAR"), 0, 0, 12, 4))));
        assertThat(replaced.body().path("layout").size()).isEqualTo(1);
        assertThat(replaced.body().path("name").asString()).isEqualTo("Nowy");

        assertThat(delete(secretary, "/finance/cockpit/dashboards/" + id).status()).isEqualTo(204);
        assertThat(get(secretary, "/finance/cockpit/dashboards/" + id).status()).isEqualTo(404);
        assertThat(auditCount("finance :: dashboard-update")).isEqualTo(2);
        assertThat(auditCount("finance :: dashboard-delete")).isEqualTo(1);
    }

    @Test
    void sharedDashboardsNeedManageRights() {
        assertThat(post(secretary, "/finance/cockpit/dashboards",
            Map.of("name", "Wspolny", "shared", true, "layout", layout())).status()).isEqualTo(403);

        Res shared = post(treasurer, "/finance/cockpit/dashboards",
            Map.of("name", "Wspolny", "shared", true, "layout", layout()));
        assertThat(shared.status()).isEqualTo(201);
        long id = shared.body().path("id").asLong();

        assertThat(get(secretary, "/finance/cockpit/dashboards/" + id).body().path("editable").asBoolean()).isFalse();
        assertThat(call(org.springframework.http.HttpMethod.PATCH, "/finance/cockpit/dashboards/" + id,
            token(sub(secretary), secretary.getDomainEmail()), Map.of("name", "Zmiana")).status()).isEqualTo(403);
        assertThat(delete(secretary, "/finance/cockpit/dashboards/" + id).status()).isEqualTo(403);
        assertThat(call(org.springframework.http.HttpMethod.PATCH, "/finance/cockpit/dashboards/" + id,
            token(sub(treasurer), treasurer.getDomainEmail()), Map.of("name", "Zmiana")).status()).isEqualTo(200);
        assertThat(post(treasurer, "/finance/cockpit/dashboards",
            Map.of("name", "zmiana", "shared", true, "layout", layout())).code()).isEqualTo("DASHBOARD_NAME_TAKEN");
        assertThat(delete(treasurer, "/finance/cockpit/dashboards/" + id).status()).isEqualTo(204);
    }

    @Test
    void theDefaultDashboardCannotBeDeleted() {
        long id = get(treasurer, "/finance/cockpit/dashboards").body().get(0).path("id").asLong();

        Res res = delete(treasurer, "/finance/cockpit/dashboards/" + id);
        assertThat(res.status()).isEqualTo(422);
        assertThat(res.code()).isEqualTo("DASHBOARD_DEFAULT_PROTECTED");
        assertThat(delete(coordinator, "/finance/cockpit/dashboards/" + id).status()).isEqualTo(404);
    }

    @Test
    void duplicatingGivesTheViewerAPrivateCopy() {
        long id = idOf(coordinator, "Okręg — składki");

        Res copy = post(coordinator, "/finance/cockpit/dashboards/" + id + "/duplicate", Map.of("name", "Moja kopia"));
        assertThat(copy.status()).isEqualTo(201);
        assertThat(copy.body().path("shared").asBoolean()).isFalse();
        assertThat(copy.body().path("defaultDashboard").asBoolean()).isFalse();
        assertThat(copy.body().path("editable").asBoolean()).isTrue();
        assertThat(copy.body().path("layout").size()).isEqualTo(4);
        assertThat(post(coordinator, "/finance/cockpit/dashboards/" + id + "/duplicate", Map.of("name", "moja KOPIA"))
            .code()).isEqualTo("DASHBOARD_NAME_TAKEN");
        assertThat(post(coordinator, "/finance/cockpit/dashboards/" + id + "/duplicate",
            Map.of("name", "Wspolna kopia", "shared", true)).status()).isEqualTo(403);
        assertThat(post(treasurer, "/finance/cockpit/dashboards/" + id + "/duplicate",
            Map.of("name", "Wspolna kopia", "shared", true)).body().path("shared").asBoolean()).isTrue();
    }

    @Test
    void invalidLayoutsAreRefusedWithACodeAndNothingIsStored() {
        assertThat(post(secretary, "/finance/cockpit/dashboards", Map.of("name", "Zly", "layout",
            List.of(tile("a", "gauge", Map.of(), 0, 0, 3, 2)))).code()).isEqualTo("TILE_WIDGET_UNKNOWN");
        assertThat(post(secretary, "/finance/cockpit/dashboards", Map.of("name", "Zly", "layout",
            List.of(tile("a", "stat", Map.of("metric", "BALANCE"), 0, 0, 3, 2),
                tile("b", "stat", Map.of("metric", "NET"), 2, 0, 3, 2)))).code()).isEqualTo("TILE_OVERLAP");
        assertThat(post(secretary, "/finance/cockpit/dashboards", Map.of("name", "Zly", "layout",
            List.of(tile("a", "stat", Map.of("metric", "BALANCE"), 11, 0, 3, 2)))).code())
            .isEqualTo("TILE_GEOMETRY_INVALID");
        assertThat(post(secretary, "/finance/cockpit/dashboards", Map.of("name", "Zly", "layout",
            List.of(tile("a", "stat", Map.of("metric", Map.of("x", 1)), 0, 0, 3, 2)))).code())
            .isEqualTo("TILE_PARAM_INVALID");
        assertThat(post(secretary, "/finance/cockpit/dashboards", Map.of("name", "  ", "layout", layout())).code())
            .isEqualTo("DASHBOARD_NAME_INVALID");
        assertThat(post(secretary, "/finance/cockpit/dashboards", Map.of("name", "Brak", "layout",
            List.of(Map.of("id", "a", "widget", "stat")))).code()).isEqualTo("TILE_INVALID");
        assertThat(get(secretary, "/finance/cockpit/dashboards").body().toString())
            .doesNotContain("Zly").doesNotContain("Brak");
    }

    @Test
    void aDistrictReaderDefaultIsTheFirstSharedDashboardTheyCanDraw() {
        assertThat(post(treasurer, "/finance/cockpit/dashboards", Map.of("name", "Ajent", "shared", true,
            "layout", List.of(tile("a", "stat", Map.of("metric", "BALANCE"), 0, 0, 3, 2)))).status()).isEqualTo(201);
        assertThat(post(treasurer, "/finance/cockpit/dashboards", Map.of("name", "Zebra", "shared", true,
            "layout", List.of(tile("a", "stat", Map.of("metric", "ARREARS_AMOUNT"), 0, 0, 3, 2)))).status())
            .isEqualTo(201);

        Res list = get(coordinator, "/finance/cockpit/dashboards");
        assertThat(texts(list.body(), "name")).containsExactly("Okręg — składki", "Zebra");
        assertThat(list.body().get(0).path("defaultDashboard").asBoolean()).isTrue();
        assertThat(list.body().get(1).path("defaultDashboard").asBoolean()).isFalse();
        assertThat(get(coordinator, "/finance/cockpit/dashboards/" + idOf(treasurer, "Ajent")).status())
            .isEqualTo(404);
    }

    @Test
    void thePrivateDashboardLimitApplies() {
        for (int i = 0; i < 30; i++) {
            createPrivate(secretary, "Pulpit " + i);
        }

        Res res = post(secretary, "/finance/cockpit/dashboards", Map.of("name", "Za duzo", "layout", layout()));
        assertThat(res.status()).isEqualTo(422);
        assertThat(res.code()).isEqualTo("DASHBOARD_LIMIT");
    }
}
