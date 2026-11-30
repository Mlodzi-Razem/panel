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

package org.mlodzirazem.panel.services.panelapi.bodies.impl;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.bodies.BodyService;
import org.mlodzirazem.panel.services.panelapi.bodies.CreationOptions;
import org.mlodzirazem.panel.services.panelapi.bodies.NewBody;
import org.mlodzirazem.panel.services.panelapi.bodies.UpdateBody;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.members.BodiesManagerGuard;
import org.mlodzirazem.panel.services.panelapi.members.CurrentMemberResolver;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyCardinality;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembershipRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyTemplate;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyTemplateMemberType;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyTemplateMemberTypeRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyTemplateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
class DefaultBodyService implements BodyService {
    private final TBodyRepository bodies;
    private final TBodyTemplateRepository templates;
    private final TBodyTemplateMemberTypeRepository memberTypes;
    private final TBodyMembershipRepository memberships;
    private final CurrentMemberResolver currentMemberResolver;
    private final BodiesManagerGuard bodiesManagerGuard;
    private final AuditLog auditLog;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public TBody get(long bodyId) {
        return bodies.findById(bodyId).orElseThrow(() -> new NotFoundException("Body", bodyId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<TBody> all() {
        return bodies.findAllWithTemplate();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TBody> districts() {
        return bodies.findAllByKind(BodyKind.DISTRICT);
    }

    @Override
    @Transactional
    public TBody create(NewBody newBody) {
        if (newBody.name().isBlank()) {
            throw new RuleViolationException("FIELD_REQUIRED", "name is required");
        }

        bodiesManagerGuard.lock();

        TBodyTemplate template = templates.findById(newBody.templateId())
                                          .orElseThrow(() -> new NotFoundException("Body template",
                                              newBody.templateId()));

        if (template.isArchived()) {
            throw new ConflictException("ORGAN_KIND_ARCHIVED", "The organ kind is archived: no new organ of it can be"
                + " created", List.of("templateId"));
        }

        TBody parent = null;

        if (template.getParentTemplate() != null) {
            if (newBody.parentBodyId() == null) {
                throw new RuleViolationException("PARENT_REQUIRED", "The body needs a parent body");
            }

            parent = get(newBody.parentBodyId());

            if (parent.getBodyTemplate() == null
                || !Objects.equals(parent.getBodyTemplate().getId(), template.getParentTemplate().getId())) {
                throw new RuleViolationException("PARENT_MISMATCH", "The parent body has a wrong template");
            }
        } else if (newBody.parentBodyId() != null) {
            throw new RuleViolationException("PARENT_NOT_ALLOWED", "The body cannot have a parent body");
        }

        checkDuplicateKind(template, parent);

        TBody body = new TBody();
        body.setBodyTemplate(template);
        body.setParentBody(parent);
        body.setName(newBody.name().strip());
        body.setEmail(newBody.email());
        body.setCode(newBody.code());
        body.setCreatedBy(currentMemberResolver.current().orElse(null));
        bodies.saveAndFlush(body);

        List<String> fields = new ArrayList<>(List.of("name", "bodyTemplate"));

        if (parent != null) {
            fields.add("parentBody");
        }

        if (newBody.email() != null) {
            fields.add("email");
        }

        auditLog.record("bodies :: create", AuditPayload.of("bodyId", body.getId()).withFields(fields));

        return body;
    }

    /**
     * How many organs of a kind may exist is the cardinality of its template: ONE_NATIONAL (statute 2026: WZ, ZK, RK,
     * KSK, KKR, KKW, the press spokesperson, the ZK IT proxy), ONE_PER_DISTRICT (WZO, ZO) or MANY. The second organ
     * of a one-per-kind template is the mistaken-entry case the stage once produced (a duplicate Zarząd Okręgu), so
     * the guard lives in the code and, as the last word, in a database trigger. The advisory lock in {@code create}
     * serialises two racing creations.
     */
    private void checkDuplicateKind(TBodyTemplate template, @Nullable TBody parent) {
        BodyKind kind = template.getKind();

        if (takenInTheCountry(template)) {
            throw new ConflictException("BODY_CARDINALITY",
                "The association already has a body of this kind (one organ of a kind in the country at most)",
                List.of("kind"));
        }

        if (parent != null && takenInTheDistrict(template, parent)) {
            throw new ConflictException("BODY_CARDINALITY",
                "This district already has a body of this kind (one organ of a kind per district at most)",
                List.of("kind", "parentBodyId"));
        }

        if (parent != null && kind == BodyKind.DISTRICT_COMMISSIONER && hasOpenCommissionerBoard(parent)) {
            throw new ConflictException("COMMISSIONER_BOARD_STILL_OPEN",
                "The district's commissioner board is not closed yet: a new one can be created once the earlier"
                    + " one has had its mandates and all of them have ended", List.of("kind", "parentBodyId"));
        }
    }

    private boolean takenInTheCountry(TBodyTemplate template) {
        return template.getCardinality() == BodyCardinality.ONE_NATIONAL && bodies.existsByTemplate(template.getId());
    }

    private boolean takenInTheDistrict(TBodyTemplate template, TBody district) {
        return template.getCardinality() == BodyCardinality.ONE_PER_DISTRICT
            && bodies.existsByTemplateAndParent(template.getId(), district.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public CreationOptions creationOptions(long templateId) {
        TBodyTemplate template = templates.findById(templateId)
                                          .orElseThrow(() -> new NotFoundException("Body template", templateId));
        BodyKind kind = template.getKind();
        TBodyTemplate parentTemplate = template.getParentTemplate();

        if (template.isArchived()) {
            return new CreationOptions(false, List.of(), "ARCHIVED");
        }

        if (takenInTheCountry(template)) {
            return new CreationOptions(false, List.of(), "ONE_NATIONAL_TAKEN");
        }

        if (parentTemplate == null) {
            return new CreationOptions(true, List.of(), null);
        }

        List<TBody> parents = bodies.findAllWithTemplate()
                                    .stream()
                                    .filter(b -> b.getBodyTemplate() != null
                                        && Objects.equals(b.getBodyTemplate().getId(), parentTemplate.getId()))
                                    .toList();
        List<Long> unavailable = parents.stream()
                                        .filter(p -> takenInTheDistrict(template, p)
                                            || kind == BodyKind.DISTRICT_COMMISSIONER && hasOpenCommissionerBoard(p))
                                        .map(TBody::getId)
                                        .toList();

        boolean creatable = unavailable.size() < parents.size();

        return new CreationOptions(creatable, unavailable, unavailable.isEmpty() ? null
            : creatable ? "SOME_DISTRICTS_TAKEN" : "ALL_DISTRICTS_TAKEN");
    }

    /**
     * A later commissioner board is a new body, not a second life of the old one (its 186 days are over for
     * good). It can be created once every earlier board of the district is closed: it had mandates and none is
     * current or planned. An empty board is still waiting for its mandates. Whether the new board is more than
     * a disguised extension is checked when its mandates are assigned, because only then its start is known.
     */
    private boolean hasOpenCommissionerBoard(TBody district) {
        LocalDate today = LocalDate.now(clock);

        return bodies.findByKindAndParent(BodyKind.DISTRICT_COMMISSIONER, district.getId())
                     .stream()
                     .map(board -> memberships.findAllByBodyId(board.getId()))
                     .anyMatch(mandates -> mandates.isEmpty() || mandates.stream().anyMatch(
                         m -> m.getValidTo() == null || m.getValidTo().isAfter(today)));
    }

    @Override
    @Transactional
    public void delete(long bodyId) {
        bodiesManagerGuard.lock();

        TBody body = get(bodyId);

        if (body.isSeeded()) {
            throw new ConflictException("BODY_IS_SEEDED",
                "The body was seeded by the panel's migrations and cannot be deleted — correcting"
                    + " the seed catalogue is a migration, not an edit");
        }

        if (bodies.countByParentBodyId(bodyId) > 0) {
            throw new ConflictException("BODY_HAS_CHILD_BODIES",
                "The body has subordinate bodies; move or delete them first", List.of("children"));
        }

        // Any row counts, VOIDED included: a voided mandate keeps its void reason and decision
        // references, and deleting the body would erase them (statute §0.6, mandate history).
        if (memberships.countByBodyId(bodyId) > 0) {
            throw new ConflictException("BODY_HAS_MEMBERSHIPS",
                "The body has mandates in its history (also voided ones); it cannot be deleted",
                List.of("memberships"));
        }

        bodies.delete(body);
        bodies.flush();

        List<String> fields = new ArrayList<>(List.of("name"));

        if (body.getCode() != null) {
            fields.add("code");
        }

        if (body.getEmail() != null) {
            fields.add("email");
        }

        auditLog.record("bodies :: delete", AuditPayload.of("bodyId", bodyId).withFields(fields));
    }

    @Override
    @Transactional
    public TBody update(long bodyId, UpdateBody update) {
        TBody body = get(bodyId);
        List<String> changed = new ArrayList<>();

        if (update.name() != null && !update.name().isBlank() && !update.name().strip().equals(body.getName())) {
            body.setName(update.name().strip());
            changed.add("name");
        }

        if (update.email() != null) {
            String email = update.email().isBlank() ? null : update.email().strip();

            if (!Objects.equals(email, body.getEmail())) {
                body.setEmail(email);
                changed.add("email");
            }
        }

        if (!changed.isEmpty()) {
            body.setUpdatedBy(currentMemberResolver.current().orElse(null));
            bodies.saveAndFlush(body);

            auditLog.record("bodies :: update", AuditPayload.of("bodyId", bodyId).withFields(changed));
        }

        return body;
    }

    @Override
    @Transactional(readOnly = true)
    public List<TBodyTemplate> templates() {
        return templates.findAll();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TBodyTemplateMemberType> memberTypes(long templateId) {
        return memberTypes.findByBodyTemplateId(templateId);
    }
}
