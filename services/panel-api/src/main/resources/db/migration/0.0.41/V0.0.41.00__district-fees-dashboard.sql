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
-- Shared dashboard "Okręg — składki" for district readers of fees: fee figures only, no ledger widgets and no
-- districtId, so the scope comes from the reader's own FEES_READ. It is not the default (global readers keep
-- "Skarbnik ZK"); for a district reader the API makes the first drawable shared dashboard their default.

INSERT INTO finance_dashboards (name, shared, is_default, layout)
VALUES ('Okręg — składki', TRUE, FALSE, $layout$[
  {"id": "sciagalnosc-stat", "widget": "stat", "title": "Ściągalność składek, 12 miesięcy", "params": {"metric": "COLLECTION_RATE", "range": "LAST_12_MONTHS"}, "x": 0, "y": 0, "w": 6, "h": 2},
  {"id": "zaleglosci-stat", "widget": "stat", "title": "Zaległości składkowe", "params": {"metric": "ARREARS_AMOUNT"}, "x": 6, "y": 0, "w": 6, "h": 2},
  {"id": "sciagalnosc", "widget": "collection", "title": "Ściągalność składek", "params": {"range": "LAST_12_MONTHS", "granularity": "MONTH"}, "x": 0, "y": 2, "w": 6, "h": 4},
  {"id": "zaleglosci", "widget": "arrearsByDistrict", "title": "Zaległości wg okręgów", "params": {"limit": "10"}, "x": 6, "y": 2, "w": 6, "h": 4}
]$layout$::jsonb);
