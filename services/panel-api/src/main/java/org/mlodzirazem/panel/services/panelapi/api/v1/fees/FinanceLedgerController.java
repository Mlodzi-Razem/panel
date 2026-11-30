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

package org.mlodzirazem.panel.services.panelapi.api.v1.fees;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.ApiException;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.Caller;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryImport;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryImportService;
import org.mlodzirazem.panel.services.panelapi.fees.LedgerHistoryReport;
import org.mlodzirazem.panel.services.panelapi.finance.FinanceCategory;
import org.mlodzirazem.panel.services.panelapi.finance.FinanceCategoryService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * The treasurer's ledger: historical import and the categories of bank and cash movements. Statements and the cash
 * book hold third-party data, so everything here but the category list needs global FEES_MANAGE.
 */
@RestController
@RequestMapping("/finance")
@RequiredArgsConstructor
@Transactional
public class FinanceLedgerController {
    private final FeeAccess access;
    private final LedgerHistoryImportService ledgerImport;
    private final FinanceCategoryService categories;
    private final JsonMapper jsonMapper;

    public record CategoryRequest(@Nullable String code, @Nullable String name, @Nullable String direction,
                                  @Nullable Integer sortOrder) {
    }

    public record ActiveRequest(@Nullable Boolean active) {
    }

    public record CategorizeRequest(@Nullable String categoryCode) {
    }

    public record CategoryResponse(long id, String code, String name, String direction, boolean active,
                                   int sortOrder) {
        static CategoryResponse of(FinanceCategory c) {
            return new CategoryResponse(c.id(), c.code(), c.name(), c.direction(), c.active(), c.sortOrder());
        }
    }

    /**
     * The body is taken as raw bytes: its SHA-256 identifies the import (the same file cannot be recorded twice)
     * and the JSON is read from the same bytes.
     */
    @PostMapping(path = "/ledger-history-imports", consumes = MediaType.APPLICATION_JSON_VALUE)
    // the import runs in its own transaction: a dry run rolls it back, which must not poison a surrounding one
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public LedgerHistoryReport importHistory(
        @RequestParam(name = "dryRun", defaultValue = "true") boolean dryRun,
        @RequestBody byte[] body
    ) {
        Caller caller = access.manager();

        if (body.length == 0) {
            throw ApiException.badRequest("LEDGER_BODY_REQUIRED", "The import body is empty", List.of());
        }

        LedgerHistoryImport request;

        try {
            request = jsonMapper.readValue(body, LedgerHistoryImport.class);
        } catch (JacksonException e) {
            // the message could quote a fragment of the file, which holds names: say only that it is not readable
            throw ApiException.badRequest("LEDGER_JSON_INVALID", "The body is not a valid ledger import", List.of());
        }

        return ledgerImport.importHistory(caller.id(), request, sha256(body), dryRun);
    }

    @GetMapping("/categories")
    @Transactional(readOnly = true)
    public List<CategoryResponse> list(@RequestParam(name = "includeInactive", defaultValue = "false") boolean all) {
        access.reader();
        return categories.categories(all).stream().map(CategoryResponse::of).toList();
    }

    @PostMapping("/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse add(@RequestBody CategoryRequest request) {
        Caller caller = access.manager();

        return CategoryResponse.of(categories.add(caller.id(), Parse.required("code", request.code()),
            Parse.required("name", request.name()), Parse.required("direction", request.direction()),
            request.sortOrder()));
    }

    @PatchMapping("/categories/{id}")
    public CategoryResponse setActive(@PathVariable("id") long id, @RequestBody ActiveRequest request) {
        Caller caller = access.manager();

        if (request.active() == null) {
            throw ApiException.badRequest("FIELD_REQUIRED", "active is required", List.of("active"));
        }

        return CategoryResponse.of(categories.setActive(caller.id(), id, request.active()));
    }

    @PutMapping("/bank-transactions/{id}/category")
    public void categorizeBankTransaction(@PathVariable("id") long id, @RequestBody CategorizeRequest request) {
        Caller caller = access.manager();
        categories.categorizeBankTransaction(caller.id(), id, blankToNull(request.categoryCode()));
    }

    @PutMapping("/cash-operations/{id}/category")
    public void categorizeCashOperation(@PathVariable("id") long id, @RequestBody CategorizeRequest request) {
        Caller caller = access.manager();
        categories.categorizeCashOperation(caller.id(), id, blankToNull(request.categoryCode()));
    }

    private static @Nullable String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
