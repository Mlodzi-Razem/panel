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
-- Treasurer's finance cockpit: dashboards made of tiles (widgets with parameters and a grid position).
-- A dashboard is private (owner only) or shared (every reader of fees, edited by global FEES_MANAGE). The layout is
-- validated by the API against the widget catalog; the database keeps only its shape.

CREATE SEQUENCE seq_finance_dashboards_id INCREMENT BY 1 CACHE 50;

CREATE TABLE finance_dashboards
(
    id                 BIGINT      NOT NULL PRIMARY KEY DEFAULT NEXTVAL('seq_finance_dashboards_id'),
    created_at         timestamptz NOT NULL             DEFAULT CURRENT_TIMESTAMP,
    updated_at         timestamptz,
    created_by_user_id BIGINT REFERENCES members (id),
    updated_by_user_id BIGINT REFERENCES members (id),

    name               TEXT        NOT NULL,
    owner_id           BIGINT REFERENCES members (id),
    shared             BOOLEAN     NOT NULL             DEFAULT FALSE,
    is_default         BOOLEAN     NOT NULL             DEFAULT FALSE,
    layout             jsonb       NOT NULL             DEFAULT '[]'::jsonb,

    CHECK (BTRIM(name) <> '' AND CHAR_LENGTH(name) <= 80),
    CHECK (shared OR owner_id IS NOT NULL),
    CHECK (NOT is_default OR (shared AND owner_id IS NULL)),
    CHECK (jsonb_typeof(layout) = 'array')
);

CREATE UNIQUE INDEX finance_dashboards_single_default_idx ON finance_dashboards (is_default) WHERE is_default;
CREATE UNIQUE INDEX finance_dashboards_shared_name_idx ON finance_dashboards (LOWER(name)) WHERE shared;
CREATE UNIQUE INDEX finance_dashboards_private_name_idx ON finance_dashboards (owner_id, LOWER(name)) WHERE NOT shared;
CREATE INDEX finance_dashboards_owner_idx ON finance_dashboards (owner_id);

INSERT INTO finance_dashboards (name, shared, is_default, layout)
VALUES ('Skarbnik ZK', TRUE, TRUE, $layout$[
  {"id": "saldo", "widget": "stat", "title": "Saldo (bank + gotówka)", "params": {"metric": "BALANCE"}, "x": 0, "y": 0, "w": 3, "h": 2},
  {"id": "wplywy", "widget": "stat", "title": "Wpływy, 12 miesięcy", "params": {"metric": "INCOME", "range": "LAST_12_MONTHS"}, "x": 3, "y": 0, "w": 3, "h": 2},
  {"id": "wydatki", "widget": "stat", "title": "Wydatki, 12 miesięcy", "params": {"metric": "EXPENSE", "range": "LAST_12_MONTHS"}, "x": 6, "y": 0, "w": 3, "h": 2},
  {"id": "sciagalnosc-stat", "widget": "stat", "title": "Ściągalność składek, 12 miesięcy", "params": {"metric": "COLLECTION_RATE", "range": "LAST_12_MONTHS"}, "x": 9, "y": 0, "w": 3, "h": 2},
  {"id": "saldo-w-czasie", "widget": "timeseries", "title": "Saldo w czasie", "params": {"series": "BALANCE", "style": "LINE", "granularity": "MONTH", "range": "LAST_12_MONTHS"}, "x": 0, "y": 2, "w": 6, "h": 4},
  {"id": "wydatki-kategorie", "widget": "byCategory", "title": "Wydatki wg kategorii", "params": {"direction": "EXPENSE", "range": "LAST_12_MONTHS", "limit": "8"}, "x": 6, "y": 2, "w": 6, "h": 4},
  {"id": "sciagalnosc", "widget": "collection", "title": "Ściągalność składek", "params": {"range": "LAST_12_MONTHS", "granularity": "MONTH"}, "x": 0, "y": 6, "w": 6, "h": 4},
  {"id": "zaleglosci", "widget": "arrearsByDistrict", "title": "Zaległości wg okręgów", "params": {"limit": "10"}, "x": 6, "y": 6, "w": 6, "h": 4},
  {"id": "najwieksze-wydatki", "widget": "table", "title": "Największe wydatki", "params": {"dataset": "LARGEST_EXPENSES", "range": "LAST_12_MONTHS", "limit": "10"}, "x": 0, "y": 10, "w": 6, "h": 4},
  {"id": "bez-dokumentu", "widget": "documentsMissing", "title": "Wydatki bez dokumentu", "params": {"range": "LAST_12_MONTHS", "limit": "10"}, "x": 6, "y": 10, "w": 6, "h": 4}
]$layout$::jsonb);
