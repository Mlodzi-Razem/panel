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

package org.mlodzirazem.panel.services.panelapi.api.v1;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.members.PermissionService;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembership;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import tools.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrganAdminApiTest extends ApiTestSupport {
    @Autowired
    PermissionService permissionService;

    TMember admin;
    TMember secretary;
    TMember plain;

    @BeforeEach
    void setUp() {
        admin = linked(newMember("Ida", "Admin", "slaskie"));
        grant(admin, body("national-it-proxy"), "PROXY");
        secretary = linked(newMember("Sam", "Secretary", "pomorskie"));
        grant(secretary, body("national-board"), "SECRETARY");
        plain = linked(newMember("Pat", "Plain", "slaskie"));
    }

    // ---- who may -----------------------------------------------------------------------------------------------

    @Test
    void onlyOrgansAdministratorsMayReadOrChangeAnything() {
        for (String path : List.of("/permissions/catalog", "/organs/kinds", "/organs/kinds/1", "/organs/kinds/1/matrix")) {
            assertThat(get(plain, path).status()).as(path).isEqualTo(403);
            assertThat(get(secretary, path).status()).as(path).isEqualTo(403);
        }

        assertThat(post(secretary, "/organs/kinds", Map.of("name", "Test X", "scope", "GLOBAL", "cardinality", "MANY",
            "functions", List.of("Członek"))).status()).isEqualTo(403);
        assertThat(call(HttpMethod.PUT, "/organs/kinds/1/matrix?dryRun=false", token(sub(secretary), secretary.getDomainEmail()),
            Map.of("cells", List.of())).status()).isEqualTo(403);
        assertThat(permissionService.of(admin.getId()).canGlobally(PermissionType.ORGANS_ADMIN)).isTrue();
    }

    @Test
    void theCatalogueListsEveryPermissionWithShortcutScopesAndDescriptions() {
        Res res = get(admin, "/permissions/catalog");

        assertThat(res.status()).isEqualTo(200);
        assertThat(res.body().path("permissions")).hasSize(PermissionType.values().length);
        JsonNode organsAdmin = null;

        for (JsonNode p : res.body().path("permissions")) {
            assertThat(p.path("short").asString()).matches("[a-z]+(\\.[a-z]+)+");
            assertThat(p.path("description").path("pl").asString()).isNotBlank();
            assertThat(p.path("scopes")).isNotEmpty();

            if (p.path("code").asString().equals("ORGANS_ADMIN")) {
                organsAdmin = p;
            }
        }

        assertThat(organsAdmin).isNotNull();
        assertThat(organsAdmin.path("short").asString()).isEqualTo("organs.admin");
        assertThat(res.body().path("groups")).isNotEmpty();
    }

    // ---- kinds -------------------------------------------------------------------------------------------------

    @Test
    void statutoryKindsCarryTheirCardinalityAndCannotBeArchivedOrExtended() {
        Res kinds = get(admin, "/organs/kinds");
        assertThat(kinds.status()).isEqualTo(200);

        Map<String, JsonNode> byKind = new LinkedHashMap<>();
        kinds.body().forEach(k -> byKind.put(k.path("kind").asString(), k));

        assertThat(byKind.get("NATIONAL_BOARD").path("cardinality").asString()).isEqualTo("ONE_NATIONAL");
        assertThat(byKind.get("NATIONAL_IT_PROXY").path("cardinality").asString()).isEqualTo("ONE_NATIONAL");
        assertThat(byKind.get("DISTRICT_BOARD").path("cardinality").asString()).isEqualTo("ONE_PER_DISTRICT");
        assertThat(byKind.get("DISTRICT_ASSEMBLY").path("cardinality").asString()).isEqualTo("ONE_PER_DISTRICT");
        // a later commissioner board is a new body (art. 44 ust. 3): many over time, one open at a time in code
        assertThat(byKind.get("DISTRICT_COMMISSIONER").path("cardinality").asString()).isEqualTo("MANY");
        assertThat(byKind.get("TEAM").path("cardinality").asString()).isEqualTo("MANY");
        assertThat(byKind.get("DISTRICT_BOARD").path("statutory").asBoolean()).isTrue();
        assertThat(byKind.get("DISTRICT_BOARD").path("organCount").asInt()).isEqualTo(17);

        long zo = byKind.get("DISTRICT_BOARD").path("id").asLong();

        assertThat(post(admin, "/organs/kinds/" + zo + "/archive", Map.of()).code()).isEqualTo("ORGAN_KIND_STATUTORY");
        assertThat(post(admin, "/organs/kinds/" + zo + "/functions", Map.of("name", "Zastępca")).code())
            .isEqualTo("ORGAN_KIND_STATUTORY");
        assertThat(patch(admin, "/organs/kinds/" + zo, Map.of("cardinality", "MANY")).code())
            .isEqualTo("ORGAN_KIND_STATUTORY");
        assertThat(patch(admin, "/organs/kinds/" + zo, Map.of("name", "Zarząd Okręgu")).status()).isEqualTo(200);
    }

    @Test
    void creatingAKindCopiesPermissionsFromAnotherKindWithinTheAllowedScopes() {
        long zo = kindId("DISTRICT_BOARD");

        Res created = post(admin, "/organs/kinds", Map.of("name", "Test Zespół okręgowy", "scope", "LOCAL",
            "cardinality", "ONE_PER_DISTRICT", "functions", List.of("Koordynator zespołu", "Członek"),
            "copyPermissionsFromKindId", zo));

        assertThat(created.status()).isEqualTo(201);
        assertThat(created.body().path("summary").path("statutory").asBoolean()).isFalse();
        assertThat(created.body().path("summary").path("kind").asString()).isEqualTo("TEAM");
        assertThat(created.body().path("functions")).hasSize(2);
        assertThat(created.body().path("functions").get(0).path("isDefault").asBoolean()).isTrue();
        assertThat(created.body().path("functions").get(0).path("code").asString()).isEqualTo("KOORDYNATOR_ZESPOLU");
        assertThat(created.body().path("parentTemplateId").asLong()).isEqualTo(kindId("DISTRICT"));

        long kind = created.body().path("summary").path("id").asLong();
        JsonNode matrix = get(admin, "/organs/kinds/" + kind + "/matrix").body();

        // both functions took what the default function of the ZO has: all of it in the district scope
        assertThat(matrix.path("cells").size()).isGreaterThan(8);
        matrix.path("cells").forEach(cell -> assertThat(cell.path("scope").asString()).isEqualTo("LOCAL"));

        // a national kind copying from a district kind skips the district scope: it has no meaning there
        Res national = post(admin, "/organs/kinds", Map.of("name", "Test Zespół krajowy", "scope", "GLOBAL",
            "cardinality", "ONE_NATIONAL", "functions", List.of("Szef"), "copyPermissionsFromKindId", zo));
        assertThat(national.status()).isEqualTo(201);
        assertThat(get(admin, "/organs/kinds/" + national.body().path("summary").path("id").asLong() + "/matrix")
            .body().path("cells")).isEmpty();
    }

    @Test
    void newKindInputIsChecked() {
        Map<String, Object> ok = Map.of("name", "Test Rodzaj", "scope", "GLOBAL", "cardinality", "MANY",
            "functions", List.of("Członek"));

        assertThat(post(admin, "/organs/kinds", Map.of("name", "Test Rodzaj", "scope", "GLOBAL", "cardinality",
            "ONE_PER_DISTRICT", "functions", List.of("Członek"))).code()).isEqualTo("CARDINALITY_NOT_ALLOWED");
        assertThat(post(admin, "/organs/kinds", Map.of("name", "Test Rodzaj", "scope", "LOCAL", "cardinality",
            "ONE_NATIONAL", "functions", List.of("Członek"))).code()).isEqualTo("CARDINALITY_NOT_ALLOWED");
        assertThat(post(admin, "/organs/kinds", Map.of("name", "Test Rodzaj", "scope", "GLOBAL", "cardinality",
            "MANY", "functions", List.of())).code()).isEqualTo("FUNCTIONS_REQUIRED");
        assertThat(post(admin, "/organs/kinds", Map.of("name", "  ", "scope", "GLOBAL", "cardinality", "MANY",
            "functions", List.of("A"))).status()).isEqualTo(400);

        assertThat(post(admin, "/organs/kinds", ok).status()).isEqualTo(201);
        assertThat(post(admin, "/organs/kinds", ok).code()).isEqualTo("ORGAN_KIND_NAME_TAKEN");
    }

    // ---- cardinality -------------------------------------------------------------------------------------------

    @Test
    void cardinalityIsEnforcedByTheApiShownInTheTemplatesAndBackedByTheDatabase() {
        long kind = createKind("Test Jedyny", "GLOBAL", "ONE_NATIONAL", "Szef");

        Map<String, Object> request = Map.of("templateId", kind, "name", "Test Jedyny organ", "code", "test-only-one");
        assertThat(post(secretary, "/bodies", request).status()).isEqualTo(201);

        Res second = post(secretary, "/bodies", Map.of("templateId", kind, "name", "Drugi", "code", "test-only-two"));
        assertThat(second.status()).isEqualTo(409);
        assertThat(second.code()).isEqualTo("BODY_CARDINALITY");

        JsonNode template = templateOf(kind);
        assertThat(template.path("creatable").asBoolean()).isFalse();
        assertThat(template.path("unavailableReason").asString()).isEqualTo("ONE_NATIONAL_TAKEN");
        assertThat(template.path("cardinality").asString()).isEqualTo("ONE_NATIONAL");

        // the database is the last word: a direct insert is refused too
        assertThatThrownBy(() -> jdbc.update("INSERT INTO bodies (body_template_id, name, code) VALUES (?, 'x', 'test-direct')",
            kind)).hasMessageContaining("BODY_CARDINALITY");

        // the cardinality of a custom kind can be relaxed, but not tightened over existing organs
        assertThat(patch(admin, "/organs/kinds/" + kind, Map.of("cardinality", "MANY")).status()).isEqualTo(200);
        assertThat(post(secretary, "/bodies", Map.of("templateId", kind, "name", "Drugi", "code", "test-only-two"))
            .status()).isEqualTo(201);
        assertThat(patch(admin, "/organs/kinds/" + kind, Map.of("cardinality", "ONE_NATIONAL")).code())
            .isEqualTo("BODY_CARDINALITY");
    }

    @Test
    void perDistrictCardinalityOfTheSeededKindsStillRefusesASecondZo() {
        Res res = post(secretary, "/bodies", Map.of("templateId", kindId("DISTRICT_BOARD"), "name", "Drugi ZO",
            "parentBodyId", district("mazowieckie").getId(), "code", "test-second-zo"));

        assertThat(res.status()).isEqualTo(409);
        assertThat(res.code()).isEqualTo("BODY_CARDINALITY");
        assertThat(templateOf(kindId("DISTRICT_BOARD")).path("creatable").asBoolean()).isFalse();
        assertThat(templateOf(kindId("DISTRICT_BOARD")).path("unavailableReason").asString())
            .isEqualTo("ALL_DISTRICTS_TAKEN");
    }

    // ---- functions ---------------------------------------------------------------------------------------------

    @Test
    void functionsOfACustomKindAreAddedRenamedAndArchivedNeverDeleted() {
        long kind = createKind("Test Zespół IT", "GLOBAL", "MANY", "Członek");
        long organ = createBody(kind, "Test Zespół IT", "test-it-team");

        Res added = post(admin, "/organs/kinds/" + kind + "/functions", Map.of("name", "Lider"));
        assertThat(added.status()).isEqualTo(201);
        assertThat(post(admin, "/organs/kinds/" + kind + "/functions", Map.of("name", "lider")).code())
            .isEqualTo("FUNCTION_NAME_TAKEN");
        long leader = functionId(added.body(), "Lider");

        assertThat(patch(admin, "/organs/functions/" + leader, Map.of("name", "Liderka lub lider")).status())
            .isEqualTo(200);

        TMember holder = newMember("Hal", "Holder", "slaskie");
        hold(holder, organ, leader);

        assertThat(post(admin, "/organs/functions/" + leader + "/archive", Map.of()).code()).isEqualTo("FUNCTION_IN_USE");

        jdbc.update("UPDATE body_memberships SET valid_to = CURRENT_DATE - 1 WHERE member_id = ?", holder.getId());
        Res archived = post(admin, "/organs/functions/" + leader + "/archive", Map.of());
        assertThat(archived.status()).isEqualTo(200);
        assertThat(archived.body().path("functions").toString()).contains("\"archived\":true");

        // the ended mandate stays; an archived function is not offered and cannot be given
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM body_memberships WHERE member_type_id = ?", Integer.class,
            leader)).isEqualTo(1);
        JsonNode detail = get(plain, "/bodies/" + organ).body();
        assertThat(detail.path("memberTypes").toString()).doesNotContain("Liderka");

        Res check = post(secretary, "/bodies/" + organ + "/memberships/check",
            Map.of("memberId", newMember("Nina", "Next", "slaskie").getId(), "memberTypeId", leader));
        assertThat(check.body().path("violations").toString()).contains("FUNCTION_ARCHIVED");

        assertThat(post(admin, "/organs/functions/" + leader + "/restore", Map.of()).status()).isEqualTo(200);
    }

    @Test
    void aKindIsArchivedOnlyWithoutOpenMandatesAndThenNoOrganOfItIsCreated() {
        long kind = createKind("Test Do archiwum", "GLOBAL", "MANY", "Członek");
        long organ = createBody(kind, "Test Organ do archiwum", "test-archive");
        long member = functionId(get(admin, "/organs/kinds/" + kind).body(), "Członek");

        TMember holder = newMember("Hal", "Holder", "slaskie");
        hold(holder, organ, member);

        assertThat(get(admin, "/organs/kinds/" + kind).body().path("archiveBlocker").asString()).isEqualTo("IN_USE");
        assertThat(post(admin, "/organs/kinds/" + kind + "/archive", Map.of()).code()).isEqualTo("ORGAN_KIND_IN_USE");

        jdbc.update("UPDATE body_memberships SET valid_to = CURRENT_DATE - 1 WHERE member_id = ?", holder.getId());
        assertThat(post(admin, "/organs/kinds/" + kind + "/archive", Map.of()).status()).isEqualTo(200);

        assertThat(templateOf(kind).path("creatable").asBoolean()).isFalse();
        assertThat(templateOf(kind).path("unavailableReason").asString()).isEqualTo("ARCHIVED");
        assertThat(post(secretary, "/bodies", Map.of("templateId", kind, "name", "Nowy", "code", "test-new-archived"))
            .code()).isEqualTo("ORGAN_KIND_ARCHIVED");

        assertThat(post(admin, "/organs/kinds/" + kind + "/restore", Map.of()).status()).isEqualTo(200);
        assertThat(templateOf(kind).path("creatable").asBoolean()).isTrue();
    }

    // ---- matrix ------------------------------------------------------------------------------------------------

    @Test
    void theMatrixPreviewSavesNothingAndTheSavedChangeReachesTheHolders() {
        long kind = createKind("Test Matryca", "GLOBAL", "MANY", "Członek");
        long organ = createBody(kind, "Test Organ matrycy", "test-matrix");
        long member = functionId(get(admin, "/organs/kinds/" + kind).body(), "Członek");
        TMember holder = newMember("Hal", "Holder", "slaskie");
        hold(holder, organ, member);

        assertThat(permissionService.of(holder.getId()).canGlobally(PermissionType.FEES_READ)).isFalse();

        Map<String, Object> grant = Map.of("cells", List.of(
            Map.of("functionId", member, "permission", "FEES_READ", "scope", "GLOBAL"),
            Map.of("functionId", member, "permission", "RECRUITMENT_READ", "scope", "GLOBAL")));

        Res preview = putMatrix(kind, true, grant);
        assertThat(preview.status()).isEqualTo(200);
        assertThat(preview.body().path("applied").asBoolean()).isFalse();
        assertThat(preview.body().path("changes")).hasSize(2);
        assertThat(preview.body().path("affectedMembers").asLong()).isEqualTo(1);
        assertThat(preview.body().path("changes").get(0).path("from").isNull()).isTrue();
        assertThat(rows(member)).isZero();
        assertThat(permissionService.of(holder.getId()).canGlobally(PermissionType.FEES_READ)).isFalse();

        // the default is a preview too
        Res defaultCall = call(HttpMethod.PUT, "/organs/kinds/" + kind + "/matrix",
            token(sub(admin), admin.getDomainEmail()), grant);
        assertThat(defaultCall.body().path("applied").asBoolean()).isFalse();
        assertThat(rows(member)).isZero();

        Res saved = putMatrix(kind, false, grant);
        assertThat(saved.body().path("applied").asBoolean()).isTrue();
        assertThat(rows(member)).isEqualTo(2);
        assertThat(permissionService.of(holder.getId()).canGlobally(PermissionType.FEES_READ)).isTrue();

        // an unchanged cell is not a change
        assertThat(putMatrix(kind, true, grant).body().path("changes")).isEmpty();

        assertThat(putMatrix(kind, false, Map.of("cells", List.of(
            Map.of("functionId", member, "permission", "FEES_READ")))).status()).isEqualTo(200);
        assertThat(rows(member)).isEqualTo(1);
        assertThat(permissionService.of(holder.getId()).canGlobally(PermissionType.FEES_READ)).isFalse();

        // the audit has permission codes and ids, never names or values
        assertThat(auditCount("organs :: matrix update")).isEqualTo(2);
        assertThat(auditPayloads("organs :: matrix update")).contains("RECRUITMENT_READ").doesNotContain("Hal");
    }

    @Test
    void scopesAreCheckedAgainstTheCatalogueAndTheKindLevel() {
        long national = createKind("Test Krajowy", "GLOBAL", "MANY", "Członek");
        long local = createKind("Test Okręgowy", "LOCAL", "MANY", "Członek");
        long nationalFunction = functionId(get(admin, "/organs/kinds/" + national).body(), "Członek");
        long localFunction = functionId(get(admin, "/organs/kinds/" + local).body(), "Członek");

        assertThat(putMatrix(national, false, cell(nationalFunction, "FEES_MANAGE", "LOCAL")).code())
            .isEqualTo("SCOPE_NOT_ALLOWED");
        assertThat(putMatrix(national, false, cell(nationalFunction, "FEES_READ", "LOCAL")).code())
            .isEqualTo("SCOPE_NOT_APPLICABLE");
        assertThat(putMatrix(local, false, cell(localFunction, "FEES_READ", "LOCAL")).status()).isEqualTo(200);
        assertThat(putMatrix(local, false, cell(localFunction, "BODY_COMPOSITION_MANAGE", "BODY")).status())
            .isEqualTo(200);
        assertThat(putMatrix(local, false, cell(nationalFunction, "FEES_READ", "GLOBAL")).code())
            .isEqualTo("FUNCTION_NOT_IN_KIND");
        assertThat(putMatrix(local, false, Map.of("cells", List.of(
            Map.of("functionId", localFunction, "permission", "FEES_READ", "scope", "GLOBAL"),
            Map.of("functionId", localFunction, "permission", "FEES_READ", "scope", "LOCAL")))).status())
            .isEqualTo(400);
        assertThat(putMatrix(local, false, cell(localFunction, "NOT_A_PERMISSION", "LOCAL")).status()).isEqualTo(400);
    }

    @Test
    void editingOneFunctionNeverChangesAnotherThatSharedItsLegacyGroup() {
        // the ZO coordinator and the ZO member both started from the group "District board"
        long zo = kindId("DISTRICT_BOARD");
        long coordinator = memberType(BodyKind.DISTRICT_BOARD, "COORDINATOR").getId();
        long ordinary = memberType(BodyKind.DISTRICT_BOARD, "MEMBER").getId();
        String before = cells(ordinary);
        String coordinatorBefore = cells(coordinator);
        assertThat(before).contains("CONTACT_PERSONAL_DATA_READ");

        try {
            Res res = putMatrix(zo, false, cell(coordinator, "CONTACT_PERSONAL_DATA_READ", null));
            assertThat(res.status()).isEqualTo(200);

            assertThat(cells(coordinator)).doesNotContain("CONTACT_PERSONAL_DATA_READ");
            assertThat(cells(ordinary)).isEqualTo(before);
        } finally {
            jdbc.update("INSERT INTO body_function_grants (member_type_id, permission_type, scope) "
                + "VALUES (?, 'CONTACT_PERSONAL_DATA_READ', 'LOCAL') ON CONFLICT DO NOTHING", coordinator);
        }

        assertThat(cells(coordinator)).isEqualTo(coordinatorBefore);
    }

    @Test
    void theLastHolderOfOrgansAdminCannotBeCutOff() {
        long proxyKind = kindId("NATIONAL_IT_PROXY");
        long proxy = memberType(BodyKind.NATIONAL_IT_PROXY, "PROXY").getId();

        Res res = putMatrix(proxyKind, false, cell(proxy, "ORGANS_ADMIN", null));

        assertThat(res.status()).isEqualTo(409);
        assertThat(res.code()).isEqualTo("LAST_PERMISSION_HOLDER");
        assertThat(cells(proxy)).contains("ORGANS_ADMIN");
        assertThat(permissionService.of(admin.getId()).canGlobally(PermissionType.ORGANS_ADMIN)).isTrue();

        // a second administrator makes it possible
        long kind = createKind("Test Zespół IT", "GLOBAL", "MANY", "Członek");
        long organ = createBody(kind, "Test Zespół IT", "test-it-team-2");
        long member = functionId(get(admin, "/organs/kinds/" + kind).body(), "Członek");
        TMember second = newMember("Ola", "Second", "slaskie");
        hold(second, organ, member);
        assertThat(putMatrix(kind, false, cell(member, "ORGANS_ADMIN", "GLOBAL")).status()).isEqualTo(200);

        try {
            assertThat(putMatrix(proxyKind, false, cell(proxy, "ORGANS_ADMIN", null)).status()).isEqualTo(200);
        } finally {
            jdbc.update("INSERT INTO body_function_grants (member_type_id, permission_type, scope) "
                + "VALUES (?, 'ORGANS_ADMIN', 'GLOBAL') ON CONFLICT DO NOTHING", proxy);
        }
    }

    // ---- helpers -----------------------------------------------------------------------------------------------

    private void hold(TMember member, long bodyId, long functionId) {
        TBodyMembership membership = new TBodyMembership();
        membership.setMember(member);
        membership.setBody(bodyRepository.findById(bodyId).orElseThrow());
        membership.setMemberType(memberTypeRepository.findById(functionId).orElseThrow());
        membership.setValidFrom(LocalDate.now().minusDays(5));
        bodyMembershipRepository.saveAndFlush(membership);
    }

    private Res putMatrix(long kind, boolean dryRun, Object body) {
        return call(HttpMethod.PUT, "/organs/kinds/" + kind + "/matrix?dryRun=" + dryRun,
            token(sub(admin), admin.getDomainEmail()), body);
    }

    private static Map<String, Object> cell(long functionId, String permission, String scope) {
        Map<String, Object> cell = new LinkedHashMap<>();
        cell.put("functionId", functionId);
        cell.put("permission", permission);
        cell.put("scope", scope);
        return Map.of("cells", List.of(cell));
    }

    private long kindId(String kind) {
        return jdbc.queryForObject("SELECT id FROM body_templates WHERE kind = ?::body_kind ORDER BY id LIMIT 1",
            Long.class, kind);
    }

    private long createKind(String name, String scope, String cardinality, String function) {
        Res res = post(admin, "/organs/kinds", Map.of("name", name, "scope", scope, "cardinality", cardinality,
            "functions", List.of(function)));
        assertThat(res.status()).isEqualTo(201);
        return res.body().path("summary").path("id").asLong();
    }

    private long createBody(long kind, String name, String code) {
        Res res = post(secretary, "/bodies", Map.of("templateId", kind, "name", name, "code", code));
        assertThat(res.status()).isEqualTo(201);
        return res.body().path("id").asLong();
    }

    private JsonNode templateOf(long kind) {
        for (JsonNode t : get(plain, "/bodies/templates").body()) {
            if (t.path("id").asLong() == kind) {
                return t;
            }
        }

        throw new AssertionError("template " + kind + " not listed");
    }

    private static long functionId(JsonNode detail, String name) {
        for (JsonNode f : detail.path("functions")) {
            if (f.path("name").asString().equals(name)) {
                return f.path("id").asLong();
            }
        }

        throw new AssertionError("function " + name + " not found");
    }

    private int rows(long functionId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM body_function_grants WHERE member_type_id = ?",
            Integer.class, functionId);
    }

    private String cells(long functionId) {
        return String.join(",", jdbc.queryForList("SELECT permission_type::text || ':' || scope::text "
            + "FROM body_function_grants WHERE member_type_id = ? ORDER BY 1", String.class, functionId));
    }
}
