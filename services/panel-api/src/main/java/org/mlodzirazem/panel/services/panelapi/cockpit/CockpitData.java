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

package org.mlodzirazem.panel.services.panelapi.cockpit;

import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Response shapes of the widgets. Amounts are strings with two decimals; periods are the first day of the bucket. */
public final class CockpitData {
    private CockpitData() {
    }

    public record Category(long id, String code, String name, String direction, boolean active) {
    }

    /** @param unit MONEY, PERCENT or COUNT; {@code previous} and {@code change} are null for snapshots. */
    public record Stat(String metric, String unit, String value, @Nullable String previous, @Nullable String change,
                       LocalDate from, LocalDate to) {
    }

    public record Point(LocalDate period, String value) {
    }

    public record Series(String series, String unit, String granularity, List<Point> points) {
    }

    /** {@code code} is the category code, UNCATEGORIZED (name null) or OTHERS (the categories beyond the limit). */
    public record CategoryShare(@Nullable Long categoryId, String code, @Nullable String name, String amount,
                                String share) {
    }

    public record ByCategory(String direction, String total, List<CategoryShare> items) {
    }

    /** @param type TEXT, MONEY, DATE or BOOLEAN */
    public record Column(String key, String type) {
    }

    public record Table(String dataset, List<Column> columns, List<Map<String, Object>> rows) {
    }

    public record CollectionPoint(LocalDate period, String expected, String collected, @Nullable String rate) {
    }

    /** @param rate percent with one decimal, null when nothing was due */
    public record Collection(String expected, String collected, @Nullable String rate, String granularity,
                             List<CollectionPoint> points) {
    }

    public record DistrictArrears(@Nullable Long districtId, @Nullable String districtName, int members, int months,
                                  String amount) {
    }

    public record ArrearsByDistrict(String total, List<DistrictArrears> items) {
    }

    /** @param kind BANK or CASH */
    public record MissingExpense(LocalDate date, String kind, String amount, @Nullable String category,
                                 @Nullable String counterparty) {
    }

    public record DocumentsMissing(int count, String total, List<MissingExpense> items) {
    }
}
