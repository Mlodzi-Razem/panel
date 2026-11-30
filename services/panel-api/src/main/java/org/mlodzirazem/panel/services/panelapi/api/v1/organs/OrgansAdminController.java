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

package org.mlodzirazem.panel.services.panelapi.api.v1.organs;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.ApiException;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.CallerResolver;
import org.mlodzirazem.panel.services.panelapi.bodies.OrganAdminService;
import org.mlodzirazem.panel.services.panelapi.bodies.OrganAdminService.CellChange;
import org.mlodzirazem.panel.services.panelapi.bodies.OrganAdminService.KindDetail;
import org.mlodzirazem.panel.services.panelapi.bodies.OrganAdminService.KindSummary;
import org.mlodzirazem.panel.services.panelapi.bodies.OrganAdminService.Matrix;
import org.mlodzirazem.panel.services.panelapi.bodies.OrganAdminService.MatrixPreview;
import org.mlodzirazem.panel.services.panelapi.bodies.OrganAdminService.NewKind;
import org.mlodzirazem.panel.services.panelapi.members.PermissionCatalog;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyCardinality;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyScope;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionScope;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Administration of organ kinds, functions and the permission matrix. Everything needs ORGANS_ADMIN in the GLOBAL
 * scope (the ZK proxy for IT, the IT team, administrators); the rules live in {@link OrganAdminService}.
 */
@RestController
@RequiredArgsConstructor
public class OrgansAdminController {
    private final CallerResolver callers;
    private final OrganAdminService organs;
    private final PermissionCatalog catalog;

    public record CatalogResponse(List<CatalogGroup> groups, List<CatalogEntry> permissions) {
    }

    public record CatalogGroup(String code, PermissionCatalog.Text name) {
    }

    public record CatalogEntry(
        PermissionType code,
        @JsonProperty("short") String shortCode,
        String group,
        PermissionCatalog.Text name,
        PermissionCatalog.Text description,
        List<PermissionScope> scopes,
        boolean sensitive
    ) {
    }

    public record CreateKindRequest(
        @Nullable String name,
        @Nullable BodyScope scope,
        @Nullable BodyCardinality cardinality,
        @Nullable List<String> functions,
        @Nullable Long copyPermissionsFromKindId
    ) {
    }

    public record UpdateKindRequest(@Nullable String name, @Nullable BodyCardinality cardinality) {
    }

    public record FunctionRequest(@Nullable String name) {
    }

    public record CellRequest(@Nullable Long functionId, @Nullable PermissionType permission, @Nullable PermissionScope scope) {
    }

    public record MatrixRequest(@Nullable List<CellRequest> cells) {
    }

    @GetMapping("/permissions/catalog")
    public CatalogResponse catalog() {
        callers.requireOrgansAdmin();

        return new CatalogResponse(
            catalog.groups().stream().map(g -> new CatalogGroup(g.code(), g.name())).toList(),
            catalog.all().stream()
                   .map(d -> new CatalogEntry(d.code(), d.shortCode(), d.groupCode(), d.name(), d.description(),
                       d.scopes().stream().sorted().toList(), d.sensitive()))
                   .toList());
    }

    @GetMapping("/organs/kinds")
    public List<KindSummary> kinds() {
        callers.requireOrgansAdmin();

        return organs.kinds();
    }

    @GetMapping("/organs/kinds/{id}")
    public KindDetail kind(@PathVariable("id") long id) {
        callers.requireOrgansAdmin();

        return organs.kind(id);
    }

    @PostMapping("/organs/kinds")
    @ResponseStatus(HttpStatus.CREATED)
    public KindDetail createKind(@RequestBody CreateKindRequest request) {
        callers.requireOrgansAdmin();

        if (request.name() == null || request.scope() == null || request.cardinality() == null) {
            throw ApiException.badRequest("FIELD_REQUIRED", "name, scope and cardinality are required",
                List.of("name", "scope", "cardinality"));
        }

        return organs.createKind(new NewKind(request.name(), request.scope(), request.cardinality(),
            request.functions() == null ? List.of() : request.functions(), request.copyPermissionsFromKindId()));
    }

    @PatchMapping("/organs/kinds/{id}")
    public KindDetail updateKind(@PathVariable("id") long id, @RequestBody UpdateKindRequest request) {
        callers.requireOrgansAdmin();

        return organs.updateKind(id, request.name(), request.cardinality());
    }

    @PostMapping("/organs/kinds/{id}/archive")
    public KindDetail archiveKind(@PathVariable("id") long id) {
        callers.requireOrgansAdmin();

        return organs.archiveKind(id);
    }

    @PostMapping("/organs/kinds/{id}/restore")
    public KindDetail restoreKind(@PathVariable("id") long id) {
        callers.requireOrgansAdmin();

        return organs.restoreKind(id);
    }

    @PostMapping("/organs/kinds/{id}/functions")
    @ResponseStatus(HttpStatus.CREATED)
    public KindDetail addFunction(@PathVariable("id") long id, @RequestBody FunctionRequest request) {
        callers.requireOrgansAdmin();

        return organs.addFunction(id, request.name() == null ? "" : request.name());
    }

    @PatchMapping("/organs/functions/{id}")
    public KindDetail renameFunction(@PathVariable("id") long id, @RequestBody FunctionRequest request) {
        callers.requireOrgansAdmin();

        return organs.renameFunction(id, request.name() == null ? "" : request.name());
    }

    @PostMapping("/organs/functions/{id}/archive")
    public KindDetail archiveFunction(@PathVariable("id") long id) {
        callers.requireOrgansAdmin();

        return organs.archiveFunction(id);
    }

    @PostMapping("/organs/functions/{id}/restore")
    public KindDetail restoreFunction(@PathVariable("id") long id) {
        callers.requireOrgansAdmin();

        return organs.restoreFunction(id);
    }

    @GetMapping("/organs/kinds/{id}/matrix")
    public Matrix matrix(@PathVariable("id") long id) {
        callers.requireOrgansAdmin();

        return organs.matrix(id);
    }

    /** {@code dryRun} defaults to true: nothing is saved unless the caller says {@code dryRun=false}. */
    @PutMapping("/organs/kinds/{id}/matrix")
    public MatrixPreview updateMatrix(
        @PathVariable("id") long id,
        @RequestParam(name = "dryRun", defaultValue = "true") boolean dryRun,
        @RequestBody MatrixRequest request
    ) {
        callers.requireOrgansAdmin();

        List<CellRequest> cells = request.cells() == null ? List.of() : request.cells();

        if (cells.stream().anyMatch(c -> c.functionId() == null || c.permission() == null)) {
            throw ApiException.badRequest("FIELD_REQUIRED", "every cell needs functionId and permission",
                List.of("cells"));
        }

        return organs.updateMatrix(id, cells.stream()
                                            .map(c -> new CellChange(c.functionId(), c.permission(), c.scope()))
                                            .toList(), dryRun);
    }
}
