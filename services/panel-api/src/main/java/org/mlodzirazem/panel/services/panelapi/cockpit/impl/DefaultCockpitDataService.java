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

package org.mlodzirazem.panel.services.panelapi.cockpit.impl;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.cockpit.CockpitData;
import org.mlodzirazem.panel.services.panelapi.cockpit.CockpitDataService;
import org.mlodzirazem.panel.services.panelapi.cockpit.CockpitScope;
import org.mlodzirazem.panel.services.panelapi.cockpit.WidgetCatalog;
import org.mlodzirazem.panel.services.panelapi.cockpit.WidgetSpec;
import org.mlodzirazem.panel.services.panelapi.core.error.InvalidInputException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * All figures are summed in SQL. The ledger is the union of bank transactions (PLN) and cash operations that were not
 * reversed. Cash withdrawals are a transfer between the bank and the cash box, so the category WYPLATA_GOTOWKI is left
 * out of income and expense figures (balances still include it). Bank charges (OPLATY_PROWIZJE) are expenses but do
 * not count as "without a document": the statement is their document.
 */
@Service
@RequiredArgsConstructor
class DefaultCockpitDataService implements CockpitDataService {
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int MAX_YEARS = 10;

    private static final String FLOWS = """
        SELECT bt.booking_date AS day, bt.amount AS amount, bt.category_id AS category_id, 'BANK' AS src
        FROM bank_transactions bt
        WHERE bt.currency = 'PLN'
        UNION ALL
        SELECT co.operation_date, co.amount, co.category_id, 'CASH'
        FROM cash_operations co
        WHERE co.reversed_at IS NULL
        """;

    /** Outgoing money of bank and cash with the flag whether any document is linked. */
    private static final String EXPENSES = """
        SELECT 'BANK' AS kind, bt.booking_date AS day, -bt.amount AS amount, bt.category_id AS category_id,
               bt.counterparty_name AS counterparty,
               EXISTS (SELECT 1 FROM accounting_document_links l WHERE l.bank_transaction_id = bt.id) AS has_doc
        FROM bank_transactions bt
        WHERE bt.currency = 'PLN' AND bt.amount < 0
        UNION ALL
        SELECT 'CASH', co.operation_date, -co.amount, co.category_id, co.description,
               EXISTS (SELECT 1 FROM accounting_document_links l WHERE l.cash_operation_id = co.id)
        FROM cash_operations co
        WHERE co.reversed_at IS NULL AND co.amount < 0
        """;

    private static final String NOT_TRANSFER = " (c.code IS NULL OR c.code <> 'WYPLATA_GOTOWKI')";

    private static final String PAID = """
        LEFT JOIN LATERAL (
            SELECT COALESCE(SUM(a.amount), 0) AS sum
            FROM fee_payment_allocations a
                     JOIN fee_payments p ON p.id = a.payment_id
            WHERE a.due_id = d.id AND p.reversed_at IS NULL
        ) paid ON TRUE
        """;

    private static final String DISTRICT_FILTER = """
         AND EXISTS (
            SELECT 1 FROM member_district_affiliations f
            WHERE f.member_id = d.member_id AND f.kind = 'PRIMARY'
              AND f.valid_from <= :today AND (f.valid_to IS NULL OR f.valid_to > :today)
              AND f.district_body_id IN (:districts))
        """;

    private final JdbcClient jdbc;
    private final Clock clock;

    private record Period(LocalDate from, LocalDate to) {
    }

    @Override
    @Transactional(readOnly = true)
    public Object data(String widget, Map<String, String> rawParams, @Nullable LocalDate from, @Nullable LocalDate to,
                       CockpitScope scope) {
        WidgetSpec spec = WidgetCatalog.require(widget);
        Map<String, String> params = WidgetCatalog.resolveParams(spec, rawParams);

        return switch (widget) {
            case "stat" -> stat(params, from, to, scope);
            case "timeseries" -> timeseries(params, from, to, scope);
            case "byCategory" -> byCategory(params, from, to, scope);
            case "table" -> table(params, from, to, scope);
            case "collection" -> collection(params, from, to, scope);
            case "arrearsByDistrict" -> arrearsByDistrict(params, scope);
            case "documentsMissing" -> documentsMissing(params, from, to, scope);
            default -> throw new InvalidInputException("TILE_WIDGET_UNKNOWN", "Unknown widget type");
        };
    }

    @Override
    @Transactional(readOnly = true)
    public List<CockpitData.Category> categories() {
        return jdbc.sql("SELECT id, code, name, direction::text AS direction, active FROM finance_categories "
                + "ORDER BY active DESC, sort_order, name")
                   .query((rs, n) -> new CockpitData.Category(rs.getLong("id"), rs.getString("code"),
                       rs.getString("name"), rs.getString("direction"), rs.getBoolean("active")))
                   .list();
    }

    // ---------------------------------------------------------------- stat

    private CockpitData.Stat stat(Map<String, String> params, @Nullable LocalDate from, @Nullable LocalDate to,
                                  CockpitScope scope) {
        String metric = params.get("metric");
        LocalDate today = LocalDate.now(clock);

        return switch (metric) {
            case "BALANCE" -> {
                scope.requireGlobal();
                LocalDate end = to == null ? today : to;
                BigDecimal now = balanceAt(end);
                Period period = ledgerPeriod(params, from, to);
                BigDecimal before = balanceAt(period.from().minusDays(1));
                yield money(metric, now, before, period);
            }
            case "INCOME", "EXPENSE", "NET" -> {
                scope.requireGlobal();
                Period period = ledgerPeriod(params, from, to);
                Period previous = previous(period);
                yield money(metric, flowFigure(metric, period), flowFigure(metric, previous), period);
            }
            case "COLLECTION_RATE" -> {
                Set<Long> districts = scope.districtFilter(id(params, "districtId"));
                Period period = feePeriod(params, from, to);
                Period previous = previous(period);
                BigDecimal[] now = collectionTotals(period, districts);
                BigDecimal[] before = collectionTotals(previous, districts);
                BigDecimal rate = rate(now[0], now[1]);
                BigDecimal prior = rate(before[0], before[1]);
                yield new CockpitData.Stat(metric, "PERCENT", rate == null ? "0.0" : rate.toPlainString(),
                    prior == null ? null : prior.toPlainString(),
                    rate == null || prior == null ? null : rate.subtract(prior).toPlainString(),
                    period.from(), period.to());
            }
            case "ARREARS_AMOUNT" -> {
                Set<Long> districts = scope.districtFilter(id(params, "districtId"));
                BigDecimal total = arrearsRows(districts, Integer.MAX_VALUE).stream()
                                                                            .map(r -> new BigDecimal(r.amount()))
                                                                            .reduce(ZERO, BigDecimal::add);
                yield new CockpitData.Stat(metric, "MONEY", fmt(total), null, null, today, today);
            }
            case "MISSING_DOCUMENTS" -> {
                scope.requireGlobal();
                Period period = ledgerPeriod(params, from, to);
                int now = missingTotals(period, List.of()).count();
                int before = missingTotals(previous(period), List.of()).count();
                yield new CockpitData.Stat(metric, "COUNT", String.valueOf(now), String.valueOf(before),
                    String.valueOf(now - before), period.from(), period.to());
            }
            default -> {
                scope.requireGlobal();
                Period period = ledgerPeriod(params, from, to);
                int now = ksefCount(period);
                int before = ksefCount(previous(period));
                yield new CockpitData.Stat(metric, "COUNT", String.valueOf(now), String.valueOf(before),
                    String.valueOf(now - before), period.from(), period.to());
            }
        };
    }

    private static CockpitData.Stat money(String metric, BigDecimal now, BigDecimal before, Period period) {
        return new CockpitData.Stat(metric, "MONEY", fmt(now), fmt(before), fmt(now.subtract(before)), period.from(),
            period.to());
    }

    private BigDecimal flowFigure(String metric, Period period) {
        BigDecimal[] totals = flowTotals(period, List.of());

        return switch (metric) {
            case "INCOME" -> totals[0];
            case "EXPENSE" -> totals[1];
            default -> totals[0].subtract(totals[1]);
        };
    }

    // ---------------------------------------------------------------- time series

    private CockpitData.Series timeseries(Map<String, String> params, @Nullable LocalDate from, @Nullable LocalDate to,
                                          CockpitScope scope) {
        scope.requireGlobal();
        String series = params.get("series");
        String granularity = params.get("granularity");
        Period period = ledgerPeriod(params, from, to);
        List<CockpitData.Point> points = new ArrayList<>();

        if (series.endsWith("BALANCE")) {
            for (BigDecimal[] row : balanceRows(period, granularity)) {
                BigDecimal value = series.equals("BANK_BALANCE") ? row[1] : row[1].add(row[2]);
                points.add(new CockpitData.Point(LocalDate.ofEpochDay(row[0].longValueExact()), fmt(value)));
            }
        } else {
            for (BigDecimal[] row : cashflowRows(period, granularity, ids(params))) {
                BigDecimal value = switch (series) {
                    case "INCOME" -> row[1];
                    case "EXPENSE" -> row[2];
                    default -> row[1].subtract(row[2]);
                };
                points.add(new CockpitData.Point(LocalDate.ofEpochDay(row[0].longValueExact()), fmt(value)));
            }
        }

        return new CockpitData.Series(series, "MONEY", granularity, points);
    }

    /** Rows of (period start as epoch day, bank balance, cash balance) at the end of each bucket. */
    private List<BigDecimal[]> balanceRows(Period period, String granularity) {
        Map<String, Object> p = new HashMap<>();
        bucket(p, granularity);
        p.put("from", period.from());
        p.put("to", period.to());

        return jdbc.sql("""
            WITH flows AS (""" + FLOWS + """
            ),
            opening AS (
                SELECT COALESCE(SUM(amount) FILTER (WHERE src = 'BANK'), 0) AS bank,
                       COALESCE(SUM(amount) FILTER (WHERE src = 'CASH'), 0) AS cash
                FROM flows WHERE day < :from
            ),
            agg AS (
                SELECT CAST(date_trunc(CAST(:g AS text), CAST(day AS timestamp)) AS date) AS p,
                       COALESCE(SUM(amount) FILTER (WHERE src = 'BANK'), 0) AS bank,
                       COALESCE(SUM(amount) FILTER (WHERE src = 'CASH'), 0) AS cash
                FROM flows WHERE day BETWEEN :from AND :to GROUP BY 1
            ),
            series AS (""" + SERIES + """
            )
            SELECT s.p AS p,
                   o.bank + SUM(COALESCE(a.bank, 0)) OVER (ORDER BY s.p) AS bank,
                   o.cash + SUM(COALESCE(a.cash, 0)) OVER (ORDER BY s.p) AS cash
            FROM series s CROSS JOIN opening o LEFT JOIN agg a ON a.p = s.p
            ORDER BY s.p
            """)
            .params(p)
            .query((rs, n) -> new BigDecimal[]{BigDecimal.valueOf(rs.getDate("p").toLocalDate().toEpochDay()),
                rs.getBigDecimal("bank"), rs.getBigDecimal("cash")})
            .list();
    }

    private static final String SERIES = """
        SELECT CAST(date_trunc(CAST(:g AS text), s) AS date) AS p
        FROM generate_series(date_trunc(CAST(:g AS text), CAST(:from AS timestamp)), CAST(:to AS timestamp),
                             make_interval(months => :step)) s
        """;

    /** Rows of (period start as epoch day, income, expense as a positive number). */
    private List<BigDecimal[]> cashflowRows(Period period, String granularity, List<Long> categories) {
        Map<String, Object> p = new HashMap<>();
        bucket(p, granularity);
        p.put("from", period.from());
        p.put("to", period.to());
        String filter = categoryFilter(p, "f.category_id", categories);

        return jdbc.sql("""
            WITH flows AS (""" + FLOWS + """
            ),
            agg AS (
                SELECT CAST(date_trunc(CAST(:g AS text), CAST(f.day AS timestamp)) AS date) AS p,
                       COALESCE(SUM(f.amount) FILTER (WHERE f.amount > 0), 0) AS income,
                       COALESCE(-SUM(f.amount) FILTER (WHERE f.amount < 0), 0) AS expense
                FROM flows f LEFT JOIN finance_categories c ON c.id = f.category_id
                WHERE f.day BETWEEN :from AND :to AND""" + NOT_TRANSFER + filter + """
                GROUP BY 1
            ),
            series AS (""" + SERIES + """
            )
            SELECT s.p AS p, COALESCE(a.income, 0) AS income, COALESCE(a.expense, 0) AS expense
            FROM series s LEFT JOIN agg a ON a.p = s.p
            ORDER BY s.p
            """)
            .params(p)
            .query((rs, n) -> new BigDecimal[]{BigDecimal.valueOf(rs.getDate("p").toLocalDate().toEpochDay()),
                rs.getBigDecimal("income"), rs.getBigDecimal("expense")})
            .list();
    }

    private BigDecimal balanceAt(LocalDate day) {
        return jdbc.sql("SELECT COALESCE(SUM(amount), 0) FROM (" + FLOWS + ") flows WHERE day <= :day")
                   .param("day", day).query(BigDecimal.class).single();
    }

    /** (income, expense) of a period; the expense is a positive number. */
    private BigDecimal[] flowTotals(Period period, List<Long> categories) {
        Map<String, Object> p = new HashMap<>();
        p.put("from", period.from());
        p.put("to", period.to());
        String filter = categoryFilter(p, "f.category_id", categories);

        return jdbc.sql("""
            SELECT COALESCE(SUM(f.amount) FILTER (WHERE f.amount > 0), 0) AS income,
                   COALESCE(-SUM(f.amount) FILTER (WHERE f.amount < 0), 0) AS expense
            FROM (""" + FLOWS + """
            ) f LEFT JOIN finance_categories c ON c.id = f.category_id
            WHERE f.day BETWEEN :from AND :to AND""" + NOT_TRANSFER + filter)
                   .params(p)
                   .query((rs, n) -> new BigDecimal[]{rs.getBigDecimal("income"), rs.getBigDecimal("expense")})
                   .single();
    }

    // ---------------------------------------------------------------- by category

    private CockpitData.ByCategory byCategory(Map<String, String> params, @Nullable LocalDate from,
                                              @Nullable LocalDate to, CockpitScope scope) {
        scope.requireGlobal();
        String direction = params.get("direction");
        int limit = Integer.parseInt(params.get("limit"));
        Period period = ledgerPeriod(params, from, to);
        Map<String, Object> p = new HashMap<>();
        p.put("from", period.from());
        p.put("to", period.to());
        String filter = categoryFilter(p, "f.category_id", ids(params));
        String sign = direction.equals("EXPENSE") ? "f.amount < 0" : "f.amount > 0";
        String value = direction.equals("EXPENSE") ? "-SUM(f.amount)" : "SUM(f.amount)";

        record Row(@Nullable Long id, @Nullable String code, @Nullable String name, BigDecimal amount) {
        }

        List<Row> rows = jdbc.sql("""
            SELECT c.id AS id, c.code AS code, c.name AS name, """ + value + """
             AS amount
            FROM (""" + FLOWS + """
            ) f LEFT JOIN finance_categories c ON c.id = f.category_id
            WHERE f.day BETWEEN :from AND :to""" + " AND " + sign + " AND " + NOT_TRANSFER + filter + """
             GROUP BY c.id, c.code, c.name
            ORDER BY amount DESC, c.name NULLS LAST
            """)
                             .params(p)
                             .query((rs, n) -> new Row(rs.getObject("id", Long.class), rs.getString("code"),
                                 rs.getString("name"), rs.getBigDecimal("amount")))
                             .list();

        BigDecimal total = rows.stream().map(Row::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<CockpitData.CategoryShare> items = new ArrayList<>();
        BigDecimal others = BigDecimal.ZERO;

        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);

            if (i < limit) {
                items.add(new CockpitData.CategoryShare(row.id(), row.code() == null ? "UNCATEGORIZED" : row.code(),
                    row.name(), fmt(row.amount()), share(row.amount(), total)));
            } else {
                others = others.add(row.amount());
            }
        }

        if (others.signum() > 0) {
            items.add(new CockpitData.CategoryShare(null, "OTHERS", null, fmt(others), share(others, total)));
        }

        return new CockpitData.ByCategory(direction, fmt(total), items);
    }

    private static String share(BigDecimal part, BigDecimal total) {
        return total.signum() == 0 ? "0.0" : part.multiply(HUNDRED).divide(total, 1, RoundingMode.HALF_UP).toPlainString();
    }

    // ---------------------------------------------------------------- tables

    private CockpitData.Table table(Map<String, String> params, @Nullable LocalDate from, @Nullable LocalDate to,
                                    CockpitScope scope) {
        scope.requireGlobal();
        String dataset = params.get("dataset");
        int limit = Integer.parseInt(params.get("limit"));
        Period period = ledgerPeriod(params, from, to);
        Map<String, Object> p = new HashMap<>();
        p.put("from", period.from());
        p.put("to", period.to());
        p.put("limit", limit);

        if (dataset.equals("LARGEST_EXPENSES")) {
            String filter = categoryFilter(p, "x.category_id", ids(params));
            List<Map<String, Object>> rows = jdbc.sql(expenseSelect(filter, false) + " LIMIT :limit")
                                                 .params(p)
                                                 .query((rs, n) -> {
                                                     Map<String, Object> row = new LinkedHashMap<>();
                                                     row.put("date", rs.getDate("day").toLocalDate().toString());
                                                     row.put("counterparty", rs.getString("counterparty"));
                                                     row.put("category", rs.getString("category_name"));
                                                     row.put("amount", fmt(rs.getBigDecimal("amount")));
                                                     row.put("hasDocument", rs.getBoolean("has_doc"));
                                                     return row;
                                                 }).list();

            return new CockpitData.Table(dataset, List.of(new CockpitData.Column("date", "DATE"),
                new CockpitData.Column("counterparty", "TEXT"), new CockpitData.Column("category", "TEXT"),
                new CockpitData.Column("amount", "MONEY"), new CockpitData.Column("hasDocument", "BOOLEAN")), rows);
        }

        String filter = categoryFilter(p, "ad.category_id", ids(params));
        String source = params.get("source");

        if (source != null) {
            p.put("source", source);
            filter += " AND ad.source = CAST(:source AS accounting_document_source)";
        }

        List<Map<String, Object>> rows = jdbc.sql("""
            SELECT COALESCE(ad.issue_date, CAST(ad.created_at AS date)) AS day, ad.number AS number,
                   ad.seller_name AS seller, ad.source::text AS source, c.name AS category_name,
                   ad.gross_amount AS gross,
                   EXISTS (SELECT 1 FROM accounting_document_links l WHERE l.document_id = ad.id) AS linked
            FROM accounting_documents ad LEFT JOIN finance_categories c ON c.id = ad.category_id
            WHERE COALESCE(ad.issue_date, CAST(ad.created_at AS date)) BETWEEN :from AND :to
            """ + filter + """
             ORDER BY day DESC, ad.id DESC
            LIMIT :limit
            """)
                                             .params(p)
                                             .query((rs, n) -> {
                                                 Map<String, Object> row = new LinkedHashMap<>();
                                                 row.put("date", rs.getDate("day").toLocalDate().toString());
                                                 row.put("number", rs.getString("number"));
                                                 row.put("seller", rs.getString("seller"));
                                                 row.put("source", rs.getString("source"));
                                                 row.put("category", rs.getString("category_name"));
                                                 BigDecimal gross = rs.getBigDecimal("gross");
                                                 row.put("gross", gross == null ? null : fmt(gross));
                                                 row.put("linked", rs.getBoolean("linked"));
                                                 return row;
                                             }).list();

        return new CockpitData.Table(dataset, List.of(new CockpitData.Column("date", "DATE"),
            new CockpitData.Column("number", "TEXT"), new CockpitData.Column("seller", "TEXT"),
            new CockpitData.Column("source", "TEXT"), new CockpitData.Column("category", "TEXT"),
            new CockpitData.Column("gross", "MONEY"), new CockpitData.Column("linked", "BOOLEAN")), rows);
    }

    // ---------------------------------------------------------------- documents without a document

    private CockpitData.DocumentsMissing documentsMissing(Map<String, String> params, @Nullable LocalDate from,
                                                          @Nullable LocalDate to, CockpitScope scope) {
        scope.requireGlobal();
        int limit = Integer.parseInt(params.get("limit"));
        Period period = ledgerPeriod(params, from, to);
        List<Long> categories = ids(params);
        Map<String, Object> p = new HashMap<>();
        p.put("from", period.from());
        p.put("to", period.to());
        p.put("limit", limit);
        String filter = categoryFilter(p, "x.category_id", categories);

        List<CockpitData.MissingExpense> items = jdbc.sql(expenseSelect(filter, true) + " LIMIT :limit")
                                                     .params(p)
                                                     .query((rs, n) -> new CockpitData.MissingExpense(
                                                         rs.getDate("day").toLocalDate(), rs.getString("kind"),
                                                         fmt(rs.getBigDecimal("amount")),
                                                         rs.getString("category_name"), rs.getString("counterparty")))
                                                     .list();
        Totals totals = missingTotals(period, categories);

        return new CockpitData.DocumentsMissing(totals.count(), fmt(totals.total()), items);
    }

    private record Totals(int count, BigDecimal total) {
    }

    private Totals missingTotals(Period period, List<Long> categories) {
        Map<String, Object> p = new HashMap<>();
        p.put("from", period.from());
        p.put("to", period.to());
        String filter = categoryFilter(p, "x.category_id", categories);
        String sql = "SELECT COUNT(*) AS n, COALESCE(SUM(sub.amount), 0) AS total FROM ("
            + expenseSelect(filter, true) + ") sub";

        return jdbc.sql(sql).params(p)
                   .query((rs, n) -> new Totals(rs.getInt("n"), rs.getBigDecimal("total"))).single();
    }

    private static String expenseSelect(String categoryFilter, boolean onlyWithoutDocument) {
        return "SELECT x.kind AS kind, x.day AS day, x.amount AS amount, x.counterparty AS counterparty, "
            + "x.has_doc AS has_doc, c.name AS category_name FROM (" + EXPENSES + ") x "
            + "LEFT JOIN finance_categories c ON c.id = x.category_id "
            + "WHERE x.day BETWEEN :from AND :to AND" + NOT_TRANSFER + categoryFilter
            + (onlyWithoutDocument ? " AND NOT x.has_doc AND (c.code IS NULL OR c.code <> 'OPLATY_PROWIZJE')" : "")
            + " ORDER BY x.amount DESC, x.day DESC";
    }

    private int ksefCount(Period period) {
        return jdbc.sql("""
            SELECT COUNT(*) FROM accounting_documents
            WHERE source = 'KSEF' AND COALESCE(issue_date, CAST(created_at AS date)) BETWEEN :from AND :to
            """).param("from", period.from()).param("to", period.to()).query(Integer.class).single();
    }

    // ---------------------------------------------------------------- fees: collection and arrears

    private CockpitData.Collection collection(Map<String, String> params, @Nullable LocalDate from,
                                              @Nullable LocalDate to, CockpitScope scope) {
        Set<Long> districts = scope.districtFilter(id(params, "districtId"));
        String granularity = params.get("granularity");
        Period period = feePeriod(params, from, to);
        Map<String, Object> p = new HashMap<>();
        bucket(p, granularity);
        p.put("from", period.from().withDayOfMonth(1));
        p.put("to", period.to());
        String filter = districtFilter(p, districts);

        record Row(LocalDate period, BigDecimal expected, BigDecimal collected) {
        }

        List<Row> rows = jdbc.sql("""
            WITH agg AS (
                SELECT CAST(date_trunc(CAST(:g AS text), CAST(d.due_month AS timestamp)) AS date) AS p,
                       SUM(d.amount) AS expected, SUM(paid.sum) AS collected
                FROM fee_dues d
                """ + PAID + """
                WHERE d.status <> 'CANCELLED' AND d.due_month BETWEEN :from AND :to
                """ + filter + """
                GROUP BY 1
            ),
            series AS (""" + SERIES + """
            )
            SELECT s.p AS p, COALESCE(a.expected, 0) AS expected, COALESCE(a.collected, 0) AS collected
            FROM series s LEFT JOIN agg a ON a.p = s.p
            ORDER BY s.p
            """)
                             .params(p)
                             .query((rs, n) -> new Row(rs.getDate("p").toLocalDate(), rs.getBigDecimal("expected"),
                                 rs.getBigDecimal("collected")))
                             .list();

        BigDecimal expected = rows.stream().map(Row::expected).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal collected = rows.stream().map(Row::collected).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<CockpitData.CollectionPoint> points = rows.stream()
            .map(r -> new CockpitData.CollectionPoint(r.period(), fmt(r.expected()), fmt(r.collected()),
                text(rate(r.expected(), r.collected()))))
            .toList();

        return new CockpitData.Collection(fmt(expected), fmt(collected), text(rate(expected, collected)), granularity,
            points);
    }

    /** (expected, collected) over the due months of a period. */
    private BigDecimal[] collectionTotals(Period period, @Nullable Set<Long> districts) {
        Map<String, Object> p = new HashMap<>();
        p.put("from", period.from().withDayOfMonth(1));
        p.put("to", period.to());
        String filter = districtFilter(p, districts);

        return jdbc.sql("""
            SELECT COALESCE(SUM(d.amount), 0) AS expected, COALESCE(SUM(paid.sum), 0) AS collected
            FROM fee_dues d
            """ + PAID + """
            WHERE d.status <> 'CANCELLED' AND d.due_month BETWEEN :from AND :to
            """ + filter)
                   .params(p)
                   .query((rs, n) -> new BigDecimal[]{rs.getBigDecimal("expected"), rs.getBigDecimal("collected")})
                   .single();
    }

    private CockpitData.ArrearsByDistrict arrearsByDistrict(Map<String, String> params, CockpitScope scope) {
        Set<Long> districts = scope.districtFilter(null);
        int limit = Integer.parseInt(params.get("limit"));
        List<CockpitData.DistrictArrears> all = arrearsRows(districts, Integer.MAX_VALUE);
        BigDecimal total = all.stream().map(r -> new BigDecimal(r.amount())).reduce(ZERO, BigDecimal::add);

        return new CockpitData.ArrearsByDistrict(fmt(total), all.stream().limit(limit).toList());
    }

    /**
     * Overdue open dues (months that ended before today, not covered by a running deferral) per primary district of
     * the member; removed members are left out. Same notion as the arrears of a member, summed in SQL.
     */
    private List<CockpitData.DistrictArrears> arrearsRows(@Nullable Set<Long> districts, int limit) {
        LocalDate today = LocalDate.now(clock);
        Map<String, Object> p = new HashMap<>();
        p.put("today", today);
        p.put("monthStart", today.withDayOfMonth(1));
        String filter = "";

        if (districts != null) {
            p.put("districts", districts);
            filter = " AND f.district_body_id IN (:districts)";
        }

        return jdbc.sql("""
            SELECT f.district_body_id AS district_id, b.name AS district_name,
                   COUNT(DISTINCT d.member_id) AS members, COUNT(*) AS months,
                   COALESCE(SUM(d.amount - paid.sum), 0) AS amount
            FROM fee_dues d
                     JOIN members m ON m.id = d.member_id AND m.status <> 'REMOVED'
            """ + PAID + """
                     LEFT JOIN member_district_affiliations f
                               ON f.member_id = d.member_id AND f.kind = 'PRIMARY'
                                   AND f.valid_from <= :today AND (f.valid_to IS NULL OR f.valid_to > :today)
                     LEFT JOIN bodies b ON b.id = f.district_body_id
            WHERE d.status = 'OPEN' AND d.due_month < :monthStart AND d.amount > paid.sum
              AND NOT EXISTS (
                SELECT 1 FROM fee_adjustments x
                WHERE x.member_id = d.member_id AND x.kind = 'DEFERRAL'
                  AND d.due_month >= x.from_month
                  AND (x.to_month IS NULL OR d.due_month <= x.to_month)
                  AND (x.revoked_from_month IS NULL OR d.due_month < x.revoked_from_month)
                  AND (x.to_month IS NULL OR x.to_month + INTERVAL '1 month' > :today))
            """ + filter + """
             GROUP BY f.district_body_id, b.name
            ORDER BY amount DESC, b.name NULLS LAST
            LIMIT :limit
            """)
                   .params(p)
                   .param("limit", limit)
                   .query((rs, n) -> new CockpitData.DistrictArrears(rs.getObject("district_id", Long.class),
                       rs.getString("district_name"), rs.getInt("members"), rs.getInt("months"),
                       fmt(rs.getBigDecimal("amount"))))
                   .list();
    }

    // ---------------------------------------------------------------- periods and helpers

    private Period ledgerPeriod(Map<String, String> params, @Nullable LocalDate from, @Nullable LocalDate to) {
        return period(params.get("range"), from, to, () -> jdbc.sql("SELECT MIN(day) FROM (" + FLOWS + ") flows")
                                                              .query(LocalDate.class).optional().orElse(null));
    }

    private Period feePeriod(Map<String, String> params, @Nullable LocalDate from, @Nullable LocalDate to) {
        return period(params.get("range"), from, to, () -> jdbc.sql("SELECT MIN(due_month) FROM fee_dues")
                                                               .query(LocalDate.class).optional().orElse(null));
    }

    private Period period(@Nullable String range, @Nullable LocalDate from, @Nullable LocalDate to,
                          java.util.function.Supplier<@Nullable LocalDate> earliest) {
        LocalDate today = LocalDate.now(clock);
        LocalDate start;
        LocalDate end = today;

        if (from != null || to != null) {
            end = to == null ? today : to;
            start = from == null ? end.minusMonths(12) : from;
        } else {
            switch (range == null ? "LAST_12_MONTHS" : range) {
                case "LAST_30_DAYS" -> start = today.minusDays(29);
                case "LAST_3_MONTHS" -> start = today.withDayOfMonth(1).minusMonths(2);
                case "LAST_6_MONTHS" -> start = today.withDayOfMonth(1).minusMonths(5);
                case "THIS_YEAR" -> start = today.withDayOfYear(1);
                case "PREVIOUS_YEAR" -> {
                    start = today.minusYears(1).withDayOfYear(1);
                    end = start.withDayOfYear(start.lengthOfYear());
                }
                case "ALL" -> {
                    LocalDate first = earliest.get();
                    start = first == null ? today : first;
                }
                default -> start = today.withDayOfMonth(1).minusMonths(11);
            }
        }

        if (end.isBefore(start)) {
            throw new InvalidInputException("INVALID_RANGE", "The end of the period is before its start");
        }

        LocalDate limit = end.minusYears(MAX_YEARS);

        return new Period(start.isBefore(limit) ? limit : start, end);
    }

    /** The period of the same length that ends the day before this one starts. */
    private static Period previous(Period period) {
        long days = period.to().toEpochDay() - period.from().toEpochDay();
        LocalDate end = period.from().minusDays(1);

        return new Period(end.minusDays(days), end);
    }

    private static void bucket(Map<String, Object> params, String granularity) {
        switch (granularity) {
            case "QUARTER" -> {
                params.put("g", "quarter");
                params.put("step", 3);
            }
            case "YEAR" -> {
                params.put("g", "year");
                params.put("step", 12);
            }
            default -> {
                params.put("g", "month");
                params.put("step", 1);
            }
        }
    }

    private static String categoryFilter(Map<String, Object> params, String column, List<Long> categories) {
        if (categories.isEmpty()) {
            return "";
        }

        params.put("categories", categories);
        return " AND " + column + " IN (:categories)";
    }

    private String districtFilter(Map<String, Object> params, @Nullable Set<Long> districts) {
        if (districts == null) {
            return "";
        }

        params.put("today", LocalDate.now(clock));
        params.put("districts", districts);
        return DISTRICT_FILTER;
    }

    private static List<Long> ids(Map<String, String> params) {
        String raw = params.get("categoryIds");

        return raw == null ? List.of() : Arrays.stream(raw.split(",")).map(Long::valueOf).toList();
    }

    private static @Nullable Long id(Map<String, String> params, String name) {
        String raw = params.get(name);

        return raw == null ? null : Long.valueOf(raw);
    }

    private static @Nullable BigDecimal rate(BigDecimal expected, BigDecimal collected) {
        return expected.signum() == 0 ? null
            : collected.multiply(HUNDRED).divide(expected, 1, RoundingMode.HALF_UP);
    }

    private static @Nullable String text(@Nullable BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }

    private static String fmt(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
