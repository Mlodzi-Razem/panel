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

package org.mlodzirazem.panel.services.panelapi.bodies.impl;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.bodies.OrganAdminService;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.InvalidInputException;
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.members.CurrentMemberResolver;
import org.mlodzirazem.panel.services.panelapi.members.PermissionCatalog;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyCardinality;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyMembershipStatus;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyScope;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyFunctionPermission;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyFunctionPermissionRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembershipRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyTemplate;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyTemplateMemberType;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyTemplateMemberTypeRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyTemplateRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.MemberStatus;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionScope;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
class DefaultOrganAdminService implements OrganAdminService {
    static final int MAX_NAME_LENGTH = 200;
    static final int MAX_NEW_FUNCTIONS = 20;

    /** Permissions without which the panel could not be administered any more: the last holder is never removed. */
    private static final List<PermissionType> LOCKOUT_GUARDED = List.of(PermissionType.ORGANS_ADMIN,
        PermissionType.BODIES_MANAGE);

    private final TBodyTemplateRepository templates;
    private final TBodyTemplateMemberTypeRepository functions;
    private final TBodyFunctionPermissionRepository matrix;
    private final TBodyRepository bodies;
    private final TBodyMembershipRepository memberships;
    private final PermissionCatalog catalog;
    private final CurrentMemberResolver currentMemberResolver;
    private final AuditLog auditLog;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public List<KindSummary> kinds() {
        return templates.findAll().stream()
                        .sorted(Comparator.comparing(TBodyTemplate::getScope)
                                          .thenComparing(TBodyTemplate::getName, String.CASE_INSENSITIVE_ORDER))
                        .map(this::summary)
                        .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public KindDetail kind(long kindId) {
        return detail(find(kindId));
    }

    @Override
    @Transactional
    public KindDetail createKind(NewKind newKind) {
        String name = name(newKind.name(), "name");
        BodyScope scope = Objects.requireNonNull(newKind.scope());
        BodyCardinality cardinality = Objects.requireNonNull(newKind.cardinality());

        checkCardinalityFitsScope(scope, cardinality);

        if (templates.findAll().stream().anyMatch(t -> t.getName().equalsIgnoreCase(name))) {
            throw new ConflictException("ORGAN_KIND_NAME_TAKEN", "An organ kind with this name exists",
                List.of("name"));
        }

        List<String> functionNames = newKind.functions().stream().map(f -> name(f, "functions")).toList();

        if (functionNames.isEmpty() || functionNames.size() > MAX_NEW_FUNCTIONS) {
            throw new RuleViolationException("FUNCTIONS_REQUIRED",
                "A new organ kind needs between 1 and " + MAX_NEW_FUNCTIONS + " functions");
        }

        if (functionNames.stream().map(n -> n.toLowerCase(Locale.ROOT)).distinct().count() != functionNames.size()) {
            throw new ConflictException("FUNCTION_NAME_TAKEN", "Function names must differ", List.of("functions"));
        }

        TBodyTemplate parentTemplate = null;

        if (scope == BodyScope.LOCAL) {
            parentTemplate = templates.findByKind(BodyKind.DISTRICT).stream().findFirst().orElseThrow(
                () -> new IllegalStateException("The district kind is missing"));
        }

        TBodyTemplate source = newKind.copyPermissionsFromKindId() == null
            ? null : find(newKind.copyPermissionsFromKindId());

        TBodyTemplate kind = new TBodyTemplate();
        kind.setName(name);
        kind.setScope(scope);
        kind.setKind(BodyKind.TEAM);
        kind.setParentTemplate(parentTemplate);
        kind.setCardinality(cardinality);
        kind.setStatutory(false);
        kind.setCreatedBy(currentMemberResolver.current().orElse(null));
        templates.saveAndFlush(kind);

        Map<String, List<TBodyFunctionPermission>> sourceCells = sourceCellsByFunctionName(source);
        List<TBodyFunctionPermission> sourceDefault = source == null ? List.of() : defaultCells(source);

        for (int i = 0; i < functionNames.size(); i++) {
            TBodyTemplateMemberType created = newFunction(kind, functionNames.get(i), i == 0);

            List<TBodyFunctionPermission> cells = sourceCells.getOrDefault(functionNames.get(i).toLowerCase(Locale.ROOT),
                sourceDefault);

            for (TBodyFunctionPermission cell : cells) {
                // "okręg organu" has no meaning for a national organ: such cells are not copied
                if (applicable(kind, cell.getScope()) && catalog.allows(cell.getPermission(), cell.getScope())) {
                    matrix.save(new TBodyFunctionPermission(created.getId(), cell.getPermission(), cell.getScope()));
                }
            }
        }

        matrix.flush();

        List<String> fields = new ArrayList<>(List.of("name", "scope", "cardinality", "functions"));

        if (source != null) {
            fields.add("copiedPermissions");
        }

        auditLog.record("organs :: kind create", AuditPayload.of("templateId", kind.getId()).withFields(fields));

        return detail(kind);
    }

    @Override
    @Transactional
    public KindDetail updateKind(long kindId, @Nullable String name, @Nullable BodyCardinality cardinality) {
        TBodyTemplate kind = find(kindId);
        List<String> changed = new ArrayList<>();

        if (name != null && !name(name, "name").equals(kind.getName())) {
            String clean = name(name, "name");

            if (templates.findAll().stream().anyMatch(t -> !t.getId().equals(kindId)
                && t.getName().equalsIgnoreCase(clean))) {
                throw new ConflictException("ORGAN_KIND_NAME_TAKEN", "An organ kind with this name exists",
                    List.of("name"));
            }

            kind.setName(clean);
            changed.add("name");
        }

        if (cardinality != null && cardinality != kind.getCardinality()) {
            if (kind.isStatutory()) {
                throw new ConflictException("ORGAN_KIND_STATUTORY",
                    "The cardinality of a kind that follows from the statute does not change here",
                    List.of("cardinality"));
            }

            checkCardinalityFitsScope(kind.getScope(), cardinality);
            checkExistingOrgansFit(kind, cardinality);
            kind.setCardinality(cardinality);
            changed.add("cardinality");
        }

        if (!changed.isEmpty()) {
            kind.setUpdatedBy(currentMemberResolver.current().orElse(null));
            templates.saveAndFlush(kind);
            auditLog.record("organs :: kind update", AuditPayload.of("templateId", kindId).withFields(changed));
        }

        return detail(kind);
    }

    @Override
    @Transactional
    public KindDetail archiveKind(long kindId) {
        TBodyTemplate kind = find(kindId);
        String blocker = archiveBlocker(kind);

        if (blocker != null) {
            throw new ConflictException(blocker.equals("STATUTORY") ? "ORGAN_KIND_STATUTORY" : "ORGAN_KIND_IN_USE",
                blocker.equals("STATUTORY")
                    ? "A kind that follows from the statute is not archived"
                    : "Organs of this kind still have current or planned mandates");
        }

        if (!kind.isArchived()) {
            kind.setArchivedAt(now());
            templates.saveAndFlush(kind);
            auditLog.record("organs :: kind archive", AuditPayload.of("templateId", kindId).withFields(List.of("archivedAt")));
        }

        return detail(kind);
    }

    @Override
    @Transactional
    public KindDetail restoreKind(long kindId) {
        TBodyTemplate kind = find(kindId);

        if (kind.isArchived()) {
            kind.setArchivedAt(null);
            templates.saveAndFlush(kind);
            auditLog.record("organs :: kind restore", AuditPayload.of("templateId", kindId).withFields(List.of("archivedAt")));
        }

        return detail(kind);
    }

    @Override
    @Transactional
    public KindDetail addFunction(long kindId, String name) {
        TBodyTemplate kind = find(kindId);
        String clean = name(name, "name");

        requireNotStatutory(kind);
        requireFreeFunctionName(kind, clean, null);

        TBodyTemplateMemberType created = newFunction(kind, clean, false);
        auditLog.record("organs :: function add",
            AuditPayload.of("templateId", kindId).withId("functionId", created.getId()).withFields(List.of("name")));

        return detail(kind);
    }

    @Override
    @Transactional
    public KindDetail renameFunction(long functionId, String name) {
        TBodyTemplateMemberType function = findFunction(functionId);
        String clean = name(name, "name");

        if (!clean.equals(function.getName())) {
            requireFreeFunctionName(function.getBodyTemplate(), clean, functionId);
            function.setName(clean);
            function.setUpdatedBy(currentMemberResolver.current().orElse(null));
            functions.saveAndFlush(function);
            auditLog.record("organs :: function update", AuditPayload.of("templateId", function.getBodyTemplate().getId())
                                                                     .withId("functionId", functionId)
                                                                     .withFields(List.of("name")));
        }

        return detail(function.getBodyTemplate());
    }

    @Override
    @Transactional
    public KindDetail archiveFunction(long functionId) {
        TBodyTemplateMemberType function = findFunction(functionId);
        requireNotStatutory(function.getBodyTemplate());

        if (memberships.countOpenMandatesOfFunction(functionId, BodyMembershipStatus.ACTIVE, today()) > 0) {
            throw new ConflictException("FUNCTION_IN_USE", "Somebody holds this function now or will hold it");
        }

        if (!function.isArchived()) {
            function.setArchivedAt(now());
            functions.saveAndFlush(function);
            auditLog.record("organs :: function archive", AuditPayload.of("templateId", function.getBodyTemplate().getId())
                                                                      .withId("functionId", functionId)
                                                                      .withFields(List.of("archivedAt")));
        }

        return detail(function.getBodyTemplate());
    }

    @Override
    @Transactional
    public KindDetail restoreFunction(long functionId) {
        TBodyTemplateMemberType function = findFunction(functionId);

        if (function.isArchived()) {
            function.setArchivedAt(null);
            functions.saveAndFlush(function);
            auditLog.record("organs :: function restore", AuditPayload.of("templateId", function.getBodyTemplate().getId())
                                                                      .withId("functionId", functionId)
                                                                      .withFields(List.of("archivedAt")));
        }

        return detail(function.getBodyTemplate());
    }

    @Override
    @Transactional(readOnly = true)
    public Matrix matrix(long kindId) {
        TBodyTemplate kind = find(kindId);
        List<TBodyTemplateMemberType> all = functions.findByBodyTemplateId(kindId);

        List<MatrixCell> cells = matrix.findByMemberTypeIdIn(all.stream().map(TBodyTemplateMemberType::getId).toList())
                                       .stream()
                                       .map(c -> new MatrixCell(c.getMemberTypeId(), c.getPermission(), c.getScope()))
                                       .sorted(Comparator.comparing(MatrixCell::functionId)
                                                         .thenComparing(c -> c.permission().ordinal()))
                                       .toList();

        return new Matrix(kind.getId(), functionViews(all), cells);
    }

    @Override
    @Transactional
    public MatrixPreview updateMatrix(long kindId, List<CellChange> requested, boolean dryRun) {
        TBodyTemplate kind = find(kindId);
        Map<Long, TBodyTemplateMemberType> ofKind = functions.findByBodyTemplateId(kindId).stream()
            .collect(Collectors.toMap(TBodyTemplateMemberType::getId, f -> f));
        Set<String> seen = new HashSet<>();

        for (CellChange change : requested) {
            TBodyTemplateMemberType function = ofKind.get(change.functionId());

            if (function == null) {
                throw new RuleViolationException("FUNCTION_NOT_IN_KIND", "The function does not belong to the kind");
            }

            if (catalog.find(change.permission()).isEmpty()) {
                throw new InvalidInputException("PERMISSION_UNKNOWN", "The permission is not in the catalogue");
            }

            if (!seen.add(change.functionId() + ":" + change.permission())) {
                throw new InvalidInputException("CELL_REPEATED", "A cell is given twice");
            }

            if (change.scope() != null) {
                if (!catalog.allows(change.permission(), change.scope())) {
                    throw new RuleViolationException("SCOPE_NOT_ALLOWED",
                        "The permission cannot be given in this scope");
                }

                if (!applicable(kind, change.scope())) {
                    throw new RuleViolationException("SCOPE_NOT_APPLICABLE",
                        "The district scope has no meaning for a national organ");
                }
            }
        }

        Map<Long, Map<PermissionType, TBodyFunctionPermission>> current = new java.util.HashMap<>();

        for (TBodyFunctionPermission cell : matrix.findByMemberTypeIdIn(List.copyOf(ofKind.keySet()))) {
            current.computeIfAbsent(cell.getMemberTypeId(), k -> new EnumMap<>(PermissionType.class))
                   .put(cell.getPermission(), cell);
        }

        Map<PermissionType, Long> guardedBefore = new EnumMap<>(PermissionType.class);
        LOCKOUT_GUARDED.forEach(p -> guardedBefore.put(p, holders(p)));
        List<MatrixChange> changes = new ArrayList<>();

        for (CellChange change : requested) {
            TBodyFunctionPermission existing = current.getOrDefault(change.functionId(), Map.of())
                                                      .get(change.permission());
            PermissionScope from = existing == null ? null : existing.getScope();

            if (from == change.scope()) {
                continue;
            }

            if (ofKind.get(change.functionId()).isArchived()) {
                throw new ConflictException("FUNCTION_ARCHIVED", "An archived function is not edited");
            }

            changes.add(new MatrixChange(change.functionId(), change.permission(), from, change.scope()));

            if (change.scope() == null) {
                matrix.delete(existing);
            } else if (existing == null) {
                matrix.save(new TBodyFunctionPermission(change.functionId(), change.permission(), change.scope()));
            } else {
                existing.setScope(change.scope());
            }
        }

        matrix.flush();

        if (LOCKOUT_GUARDED.stream().anyMatch(p -> guardedBefore.get(p) > 0 && holders(p) == 0)) {
            throw new ConflictException("LAST_PERMISSION_HOLDER",
                "The change would leave nobody able to administer organs or manage bodies");
        }

        Set<Long> changedFunctions = changes.stream().map(MatrixChange::functionId).collect(Collectors.toSet());
        long affected = changedFunctions.isEmpty() ? 0
            : memberships.countCurrentHolders(changedFunctions, MemberStatus.REMOVED, BodyMembershipStatus.ACTIVE,
            today());

        if (dryRun) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
        } else if (!changes.isEmpty()) {
            Set<String> fields = new TreeSet<>();
            changes.forEach(c -> fields.add(c.permission().name()));
            auditLog.record("organs :: matrix update", AuditPayload.of("templateId", kindId).withFields(fields));
        }

        return new MatrixPreview(!dryRun, List.copyOf(changes), affected);
    }

    // ---------------------------------------------------------------------------------------------------------

    private long holders(PermissionType permission) {
        return memberships.countCurrentHoldersOf(PermissionScope.GLOBAL, permission, MemberStatus.REMOVED,
            BodyMembershipStatus.ACTIVE, today());
    }

    private TBodyTemplate find(long kindId) {
        return templates.findById(kindId).orElseThrow(() -> new NotFoundException("Organ kind", kindId));
    }

    private TBodyTemplateMemberType findFunction(long functionId) {
        return functions.findById(functionId).orElseThrow(() -> new NotFoundException("Function", functionId));
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private ZonedDateTime now() {
        return ZonedDateTime.now(clock.withZone(ZoneOffset.UTC));
    }

    private static String name(@Nullable String value, String field) {
        String clean = value == null ? "" : value.strip();

        if (clean.isEmpty() || clean.length() > MAX_NAME_LENGTH) {
            throw new InvalidInputException("FIELD_REQUIRED", "The " + field + " is required (max "
                + MAX_NAME_LENGTH + " characters)");
        }

        return clean;
    }

    private static void checkCardinalityFitsScope(BodyScope scope, BodyCardinality cardinality) {
        boolean fits = cardinality == BodyCardinality.MANY
            || cardinality == BodyCardinality.ONE_NATIONAL && scope == BodyScope.GLOBAL
            || cardinality == BodyCardinality.ONE_PER_DISTRICT && scope == BodyScope.LOCAL;

        if (!fits) {
            throw new RuleViolationException("CARDINALITY_NOT_ALLOWED",
                "A national kind may have one organ in the country or many; a district kind one per district or many");
        }
    }

    private void checkExistingOrgansFit(TBodyTemplate kind, BodyCardinality cardinality) {
        List<TBody> existing = bodies.findAllWithTemplate().stream()
            .filter(b -> b.getBodyTemplate() != null && Objects.equals(b.getBodyTemplate().getId(), kind.getId()))
            .toList();

        boolean breaks = switch (cardinality) {
            case MANY -> false;
            case ONE_NATIONAL -> existing.size() > 1;
            case ONE_PER_DISTRICT -> existing.stream()
                .collect(Collectors.groupingBy(b -> b.getParentBody() == null ? -1L : b.getParentBody().getId(),
                    Collectors.counting()))
                .values().stream().anyMatch(n -> n > 1);
        };

        if (breaks) {
            throw new ConflictException("BODY_CARDINALITY",
                "There are already more organs of this kind than the new setting allows", List.of("cardinality"));
        }
    }

    /** District scope means "the district of the organ": national organs have none. */
    private static boolean applicable(TBodyTemplate kind, PermissionScope scope) {
        return !(scope == PermissionScope.LOCAL && kind.getScope() == BodyScope.GLOBAL);
    }

    private void requireNotStatutory(TBodyTemplate kind) {
        if (kind.isStatutory()) {
            throw new ConflictException("ORGAN_KIND_STATUTORY",
                "Functions of a kind that follows from the statute are changed by migration, not here");
        }
    }

    private void requireFreeFunctionName(TBodyTemplate kind, String name, @Nullable Long exceptId) {
        boolean taken = functions.findByBodyTemplateId(kind.getId()).stream()
            .anyMatch(f -> !Objects.equals(f.getId(), exceptId) && f.getName().equalsIgnoreCase(name));

        if (taken) {
            throw new ConflictException("FUNCTION_NAME_TAKEN", "This organ kind has a function with this name",
                List.of("name"));
        }
    }

    private TBodyTemplateMemberType newFunction(TBodyTemplate kind, String name, boolean isDefault) {
        Set<String> codes = functions.findByBodyTemplateId(kind.getId()).stream()
            .map(f -> f.getCode() == null ? "" : f.getCode()).collect(Collectors.toSet());
        String base = codeFrom(name);
        String code = base;

        for (int n = 2; codes.contains(code); n++) {
            code = base + "_" + n;
        }

        TBodyTemplateMemberType function = new TBodyTemplateMemberType();
        function.setBodyTemplate(kind);
        function.setName(name);
        function.setCode(code);
        function.setDefaultType(isDefault);
        function.setCreatedBy(currentMemberResolver.current().orElse(null));

        return functions.saveAndFlush(function);
    }

    static String codeFrom(String name) {
        String ascii = Normalizer.normalize(name.replace('ł', 'l').replace('Ł', 'L'), Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "");
        String code = ascii.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_+|_+$", "");

        if (code.isEmpty()) {
            code = "FUNCTION";
        }

        return code.length() > 40 ? code.substring(0, 40) : code;
    }

    private Map<String, List<TBodyFunctionPermission>> sourceCellsByFunctionName(@Nullable TBodyTemplate source) {
        Map<String, List<TBodyFunctionPermission>> result = new java.util.HashMap<>();

        if (source != null) {
            for (TBodyTemplateMemberType f : functions.findByBodyTemplateId(source.getId())) {
                result.put(f.getName().toLowerCase(Locale.ROOT), matrix.findByMemberTypeId(f.getId()));
            }
        }

        return result;
    }

    private List<TBodyFunctionPermission> defaultCells(TBodyTemplate source) {
        return functions.findByBodyTemplateId(source.getId()).stream()
                        .filter(f -> f.isDefaultType() && !f.isArchived())
                        .findFirst()
                        .map(f -> matrix.findByMemberTypeId(f.getId()))
                        .orElse(List.of());
    }

    private @Nullable String archiveBlocker(TBodyTemplate kind) {
        if (kind.isStatutory()) {
            return "STATUTORY";
        }

        return memberships.countOpenMandatesOfKind(kind.getId(), BodyMembershipStatus.ACTIVE, today()) > 0
            ? "IN_USE" : null;
    }

    private KindSummary summary(TBodyTemplate t) {
        return new KindSummary(t.getId(), t.getName(), t.getKind(), t.getScope(), t.getCardinality(), t.isStatutory(),
            t.isArchived(), bodies.countByBodyTemplateId(t.getId()),
            (int) functions.findByBodyTemplateId(t.getId()).stream().filter(f -> !f.isArchived()).count());
    }

    private KindDetail detail(TBodyTemplate kind) {
        return new KindDetail(summary(kind), kind.getParentTemplate() == null ? null : kind.getParentTemplate().getId(),
            functionViews(functions.findByBodyTemplateId(kind.getId())), archiveBlocker(kind));
    }

    private List<FunctionView> functionViews(List<TBodyTemplateMemberType> all) {
        return all.stream()
                  .sorted(Comparator.comparing(TBodyTemplateMemberType::getId))
                  .map(f -> new FunctionView(f.getId(), f.getName(), f.getCode(), f.isDefaultType(), f.isArchived(),
                      memberships.countCurrentHolders(List.of(f.getId()), MemberStatus.REMOVED,
                          BodyMembershipStatus.ACTIVE, today())))
                  .toList();
    }
}
