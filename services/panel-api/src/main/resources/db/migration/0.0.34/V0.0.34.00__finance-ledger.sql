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

-- Finance ledger: categories for every bank/cash movement, cash book, accounting documents (KSeF-ready),
-- and the LEDGER_HISTORY import format for the treasurer's historical spreadsheet.

CREATE TYPE finance_direction AS ENUM ('INCOME', 'EXPENSE');

CREATE SEQUENCE seq_finance_categories_id INCREMENT BY 1 CACHE 50;

CREATE TABLE finance_categories
(
    id                 BIGINT            NOT NULL PRIMARY KEY DEFAULT NEXTVAL('seq_finance_categories_id'),
    created_at         timestamptz       NOT NULL             DEFAULT CURRENT_TIMESTAMP,
    updated_at         timestamptz,
    created_by_user_id BIGINT REFERENCES members (id),
    updated_by_user_id BIGINT REFERENCES members (id),

    code               TEXT              NOT NULL,
    name               TEXT              NOT NULL,
    direction          finance_direction NOT NULL,
    active             BOOLEAN           NOT NULL             DEFAULT TRUE,
    sort_order         INTEGER           NOT NULL             DEFAULT 0,

    UNIQUE (code),
    CHECK (code ~ '^[A-Z][A-Z0-9_]{0,63}$'),
    CHECK (BTRIM(name) <> '')
);

INSERT INTO finance_categories (code, name, direction, sort_order)
VALUES ('SKLADKA', 'Składka członkowska', 'INCOME', 10),
       ('SKLADKA_BYLI', 'Składka od osoby już nienależącej', 'INCOME', 15),
       ('DAROWIZNA', 'Darowizna', 'INCOME', 20),
       ('ZWROT', 'Zwrot', 'INCOME', 30),
       ('INNY_PRZYCHOD', 'Inny przychód', 'INCOME', 90),
       ('BILETY', 'Bilety', 'EXPENSE', 110),
       ('BIURO', 'Biuro', 'EXPENSE', 120),
       ('DRUK', 'Druk', 'EXPENSE', 130),
       ('SERWERY', 'Serwery i oprogramowanie', 'EXPENSE', 140),
       ('JEDZENIE', 'Jedzenie', 'EXPENSE', 150),
       ('WYPLATA_GOTOWKI', 'Wypłata gotówki', 'EXPENSE', 160),
       ('REKLAMA', 'Reklamy, promocja', 'EXPENSE', 170),
       ('AKCESORIA', 'Akcesoria', 'EXPENSE', 180),
       ('OPLATY_PROWIZJE', 'Opłaty i prowizje', 'EXPENSE', 190),
       ('PRZESYLKI', 'Przesyłki', 'EXPENSE', 200),
       ('KWIATY', 'Kwiaty', 'EXPENSE', 210),
       ('NOCLEGI', 'Noclegi', 'EXPENSE', 220),
       ('LOKAL', 'Lokal', 'EXPENSE', 230),
       ('INNY_WYDATEK', 'Inny wydatek', 'EXPENSE', 290);

-- historical spreadsheet import reuses the statement-import bookkeeping
ALTER TABLE bank_statement_imports
    DROP CONSTRAINT bank_statement_imports_format_check;

ALTER TABLE bank_statement_imports
    ADD CONSTRAINT bank_statement_imports_format_check CHECK (format IN ('CAMT_053', 'MT940', 'LEDGER_HISTORY'));

ALTER TABLE bank_transactions
    ADD COLUMN category_id    BIGINT REFERENCES finance_categories (id),
    ADD COLUMN balance_after  NUMERIC(14, 2),
    ADD COLUMN operation_type TEXT,
    ADD COLUMN ledger_note    TEXT;

CREATE INDEX bank_transactions_category_idx ON bank_transactions (category_id, booking_date);

CREATE SEQUENCE seq_cash_operations_id INCREMENT BY 1 CACHE 50;

CREATE TABLE cash_operations
(
    id                 BIGINT         NOT NULL PRIMARY KEY DEFAULT NEXTVAL('seq_cash_operations_id'),
    created_at         timestamptz    NOT NULL             DEFAULT CURRENT_TIMESTAMP,
    updated_at         timestamptz,
    created_by_user_id BIGINT REFERENCES members (id),
    updated_by_user_id BIGINT REFERENCES members (id),

    stable_key         TEXT           NOT NULL,
    import_id          BIGINT REFERENCES bank_statement_imports (id),
    operation_date     DATE           NOT NULL,
    amount             NUMERIC(14, 2) NOT NULL,
    currency           CHAR(3)        NOT NULL             DEFAULT 'PLN',
    category_id        BIGINT REFERENCES finance_categories (id),
    description        TEXT,
    recorded_by_id     BIGINT         NOT NULL REFERENCES members (id),
    reversed_at        timestamptz,
    reversed_by_id     BIGINT REFERENCES members (id),
    reversal_reason    TEXT,

    UNIQUE (stable_key),
    CHECK (amount <> 0),
    CHECK (currency = 'PLN'),
    CHECK ((reversed_at IS NULL) = (reversed_by_id IS NULL) AND (reversed_at IS NULL) = (reversal_reason IS NULL))
);

CREATE INDEX cash_operations_date_idx ON cash_operations (operation_date);
CREATE INDEX cash_operations_category_idx ON cash_operations (category_id, operation_date);

CREATE TYPE accounting_document_type AS ENUM ('INVOICE', 'CORRECTIVE_INVOICE', 'RECEIPT', 'OTHER');

CREATE TYPE accounting_document_source AS ENUM ('MANUAL', 'IMPORT', 'KSEF');

CREATE SEQUENCE seq_accounting_documents_id INCREMENT BY 1 CACHE 50;

CREATE TABLE accounting_documents
(
    id                 BIGINT                     NOT NULL PRIMARY KEY DEFAULT NEXTVAL('seq_accounting_documents_id'),
    created_at         timestamptz                NOT NULL             DEFAULT CURRENT_TIMESTAMP,
    updated_at         timestamptz,
    created_by_user_id BIGINT REFERENCES members (id),
    updated_by_user_id BIGINT REFERENCES members (id),

    document_type      accounting_document_type   NOT NULL,
    source             accounting_document_source NOT NULL,
    number             TEXT                       NOT NULL,
    issue_date         DATE,
    seller_name        TEXT,
    seller_nip         TEXT,
    buyer_nip          TEXT,
    net_amount         NUMERIC(14, 2),
    vat_amount         NUMERIC(14, 2),
    gross_amount       NUMERIC(14, 2),
    currency           CHAR(3)                    NOT NULL             DEFAULT 'PLN',
    category_id        BIGINT REFERENCES finance_categories (id),
    ksef_number        TEXT,
    ksef_received_at   timestamptz,
    ksef_xml_sha256    TEXT,
    storage_path       TEXT,
    note               TEXT,

    CHECK (BTRIM(number) <> ''),
    CHECK (seller_nip IS NULL OR seller_nip ~ '^[0-9]{10}$'),
    CHECK (buyer_nip IS NULL OR buyer_nip ~ '^[0-9]{10}$'),
    CHECK ((source = 'KSEF') = (ksef_number IS NOT NULL)),
    CHECK (ksef_xml_sha256 IS NULL OR ksef_xml_sha256 ~ '^[0-9a-f]{64}$')
);

CREATE UNIQUE INDEX accounting_documents_ksef_number_idx ON accounting_documents (ksef_number) WHERE ksef_number IS NOT NULL;
CREATE INDEX accounting_documents_issue_date_idx ON accounting_documents (issue_date);

CREATE SEQUENCE seq_accounting_document_links_id INCREMENT BY 1 CACHE 50;

CREATE TABLE accounting_document_links
(
    id                  BIGINT         NOT NULL PRIMARY KEY DEFAULT NEXTVAL('seq_accounting_document_links_id'),
    created_at          timestamptz    NOT NULL             DEFAULT CURRENT_TIMESTAMP,
    updated_at          timestamptz,
    created_by_user_id  BIGINT REFERENCES members (id),
    updated_by_user_id  BIGINT REFERENCES members (id),

    document_id         BIGINT         NOT NULL REFERENCES accounting_documents (id),
    bank_transaction_id BIGINT REFERENCES bank_transactions (id),
    cash_operation_id   BIGINT REFERENCES cash_operations (id),
    amount              NUMERIC(14, 2),

    CHECK ((bank_transaction_id IS NULL) <> (cash_operation_id IS NULL))
);

CREATE UNIQUE INDEX accounting_document_links_bank_idx
    ON accounting_document_links (document_id, bank_transaction_id) WHERE bank_transaction_id IS NOT NULL;
CREATE UNIQUE INDEX accounting_document_links_cash_idx
    ON accounting_document_links (document_id, cash_operation_id) WHERE cash_operation_id IS NOT NULL;
CREATE INDEX accounting_document_links_bank_tx_idx ON accounting_document_links (bank_transaction_id);
CREATE INDEX accounting_document_links_cash_op_idx ON accounting_document_links (cash_operation_id);
