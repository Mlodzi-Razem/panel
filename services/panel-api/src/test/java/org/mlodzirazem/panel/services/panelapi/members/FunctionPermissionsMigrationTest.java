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

package org.mlodzirazem.panel.services.panelapi.members;

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyTemplateMemberType;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Migration 0.0.39 moved what a function may do from shared permission groups to one row per (function, permission).
 * The hard condition: nobody's effective permissions change. The groups are left as they were, so the test can
 * compute "before" from them and compare it with what the panel computes "after".
 */
@SpringBootTest
@PostgresTest
class FunctionPermissionsMigrationTest extends DomainTestSupport {
    private static final Set<String> ADDED = Set.of("ORGANS_ADMIN", "BODY_COMPOSITION_MANAGE");

    @Autowired
    PermissionService permissionService;

    @Test
    void everyFunctionHoldsExactlyWhatItsGroupGave() {
        String legacy = "SELECT mt.id AS fid, gp.permission_type::text AS perm, g.scope::text AS scope "
            + "FROM body_template_member_types mt JOIN permission_group g ON g.id = mt.permission_group_id "
            + "JOIN permission_group_permissions gp ON gp.permission_group_id = g.id";
        String current = "SELECT member_type_id AS fid, permission_type::text AS perm, scope::text AS scope "
            + "FROM body_function_grants";

        assertThat(jdbc.queryForList("SELECT * FROM (" + legacy + ") a EXCEPT SELECT * FROM (" + current + ") b"))
            .as("a permission of the groups is missing from the matrix").isEmpty();

        // the only addition of 0.0.39: ORGANS_ADMIN for the ZK proxy for IT (owner's decision);
        // BODY_COMPOSITION_MANAGE is seeded later by 0.0.40 and checked in BodyCompositionApiTest
        assertThat(jdbc.queryForList("SELECT b.fid, b.perm, b.scope FROM (" + current + ") b "
            + "WHERE b.perm <> 'BODY_COMPOSITION_MANAGE' EXCEPT SELECT * FROM (" + legacy + ") a"))
            .hasSize(1)
            .allSatisfy(row -> {
                assertThat(row.get("perm")).isEqualTo("ORGANS_ADMIN");
                assertThat(row.get("scope")).isEqualTo("GLOBAL");
            });
        assertThat(jdbc.queryForObject("SELECT t.kind::text FROM body_function_grants p "
            + "JOIN body_template_member_types mt ON mt.id = p.member_type_id "
            + "JOIN body_templates t ON t.id = mt.body_template_id WHERE p.permission_type = 'ORGANS_ADMIN'", String.class))
            .isEqualTo("NATIONAL_IT_PROXY");
    }

    @Test
    void everyFunctionHolderHasTheSameEffectivePermissionsAsTheGroupsGave() {
        List<TBody> allBodies = bodyRepository.findAllWithTemplate();
        List<Checked> checked = new ArrayList<>();

        for (TBodyTemplateMemberType type : memberTypeRepository.findAll()) {
            TBody body = allBodies.stream()
                                  .filter(b -> b.getBodyTemplate() != null
                                      && b.getBodyTemplate().getId().equals(type.getBodyTemplate().getId()))
                                  .findFirst().orElse(null);

            if (body == null || type.getPermissionGroup() == null) {
                continue;
            }

            TMember member = newMember("Test", "Holder" + type.getId(), "opolskie");
            grant(member, body, type.getCode());
            checked.add(new Checked(member.getId(), type.getId(), body));
        }

        assertThat(checked).hasSizeGreaterThan(25);

        for (Checked c : checked) {
            assertThat(grantsOf(c.memberId())).as("function %s", c.typeId())
                .containsExactlyInAnyOrderElementsOf(expectedFromGroups(c.typeId(), c.body()));
        }
    }

    private record Checked(long memberId, long typeId, TBody body) {
    }

    /** What the groups gave: (permission, scope, target) as the panel represents a grant. */
    private Set<String> expectedFromGroups(long typeId, TBody body) {
        Set<String> expected = new HashSet<>();

        for (Map<String, Object> row : jdbc.queryForList("SELECT gp.permission_type::text AS perm, g.scope::text AS scope "
            + "FROM body_template_member_types mt JOIN permission_group g ON g.id = mt.permission_group_id "
            + "JOIN permission_group_permissions gp ON gp.permission_group_id = g.id WHERE mt.id = ?", typeId)) {
            String scope = (String) row.get("scope");
            boolean isDistrict = body.getBodyTemplate().getKind().name().equals("DISTRICT");
            Long district = isDistrict ? body.getId() : body.getParentBody() == null ? null : body.getParentBody().getId();

            switch (scope) {
                case "GLOBAL" -> expected.add(row.get("perm") + "/GLOBAL/null/" + body.getId());
                case "BODY" -> expected.add(row.get("perm") + "/BODY/" + body.getId() + "/" + body.getId());
                default -> {
                    if (district != null) {
                        expected.add(row.get("perm") + "/LOCAL/" + district + "/" + body.getId());
                    }
                }
            }
        }

        return expected;
    }

    private Set<String> grantsOf(long memberId) {
        Set<String> result = new HashSet<>();

        permissionService.of(memberId).grants().forEach(g -> {
            // intended additions: ORGANS_ADMIN of the IT proxy (0.0.39), BODY_COMPOSITION_MANAGE seed (0.0.40)
            if (ADDED.contains(g.permission().name())) {
                return;
            }

            result.add(g.permission() + "/" + g.scope() + "/" + g.targetId() + "/" + g.viaBodyId());
        });

        return result;
    }
}
