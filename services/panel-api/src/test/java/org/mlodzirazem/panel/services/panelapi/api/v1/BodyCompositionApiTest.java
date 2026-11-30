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
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BodyCompositionApiTest extends ApiTestSupport {
    TMember coordinator;
    TMember zkMember;
    TMember plain;
    TMember candidate;
    long ownBoard;
    long otherBoard;

    @BeforeEach
    void setUp() {
        ownBoard = board("mazowieckie").getId();
        otherBoard = board("slaskie").getId();
        coordinator = linked(newMember("Cora", "Koordynator", "mazowieckie"));
        grant(coordinator, board("mazowieckie"), "COORDINATOR");
        zkMember = linked(newMember("Zenon", "Krajowy", "slaskie"));
        grant(zkMember, body("national-board"), "MEMBER");
        plain = linked(newMember("Pat", "Plain", "slaskie"));
        candidate = newMember("Kamil", "Kandydat", "mazowieckie");
        jdbc.update("UPDATE bodies SET email = 'zo.mazowieckie@mlodzirazem.org' WHERE id = ?", ownBoard);
    }

    private Map<String, Object> assignment(TMember member) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("memberId", member.getId());
        request.put("memberTypeId", memberType(BodyKind.DISTRICT_BOARD, "MEMBER").getId());
        // the tiny test district makes the ZO size warning apply; confirming it is part of the normal flow
        request.put("confirmedWarnings", List.of("DISTRICT_BOARD_SIZE_EXCEEDS_STATUTE", "FULL_LEGAL_CAPACITY_REQUIRED"));

        return request;
    }

    private TMember organAdmin() {
        TMember admin = linked(newMember("Ada", "Admin", "pomorskie"));
        grant(admin, body("national-it-proxy"), "PROXY");

        return admin;
    }

    @Test
    void theSeededGrantsGiveTheZoCoordinatorOwnBodyScopeAndEveryZkFunctionGlobalScope() {
        assertThat(jdbc.queryForObject("SELECT g.scope::text FROM body_function_grants g JOIN body_template_member_types mt "
            + "ON mt.id = g.member_type_id JOIN body_templates t ON t.id = mt.body_template_id "
            + "WHERE t.kind = 'DISTRICT_BOARD' AND mt.code = 'COORDINATOR' AND g.permission_type = 'BODY_COMPOSITION_MANAGE'",
            String.class)).isEqualTo("BODY");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM body_template_member_types mt JOIN body_templates t "
            + "ON t.id = mt.body_template_id WHERE t.kind = 'NATIONAL_BOARD'", Integer.class))
            .isEqualTo(jdbc.queryForObject("SELECT count(*) FROM body_function_grants g JOIN body_template_member_types mt "
                + "ON mt.id = g.member_type_id JOIN body_templates t ON t.id = mt.body_template_id "
                + "WHERE t.kind = 'NATIONAL_BOARD' AND g.permission_type = 'BODY_COMPOSITION_MANAGE' AND g.scope = 'GLOBAL'",
                Integer.class));
    }

    @Test
    void theDetailTellsWhatTheCallerMayDoWithTheOrgan() {
        assertThat(get(coordinator, "/bodies/" + ownBoard).body().path("access").path("canManageComposition").asBoolean()).isTrue();
        assertThat(get(coordinator, "/bodies/" + ownBoard).body().path("access").path("canManageBodies").asBoolean()).isFalse();
        assertThat(get(coordinator, "/bodies/" + otherBoard).body().path("access").path("canManageComposition").asBoolean()).isFalse();
        assertThat(get(zkMember, "/bodies/" + otherBoard).body().path("access").path("canManageComposition").asBoolean()).isTrue();
        assertThat(get(plain, "/bodies/" + ownBoard).body().path("access").path("canManageComposition").asBoolean()).isFalse();
        assertThat(get(plain, "/bodies/" + ownBoard).body().path("access").path("canManageLinkedResources").asBoolean()).isFalse();
    }

    @Test
    void theCoordinatorEditsTheCompositionOfTheOwnOrganOnly() {
        Res check = post(coordinator, "/bodies/" + ownBoard + "/memberships/check", assignment(candidate));
        assertThat(check.status()).isEqualTo(200);

        Res assigned = post(coordinator, "/bodies/" + ownBoard + "/memberships", assignment(candidate));
        assertThat(assigned.status()).as(assigned.body().toString()).isEqualTo(201);
        long membershipId = assigned.body().path("membership").path("id").asLong();

        assertThat(get(coordinator, "/bodies/" + ownBoard + "/memberships").status()).isEqualTo(200);

        Res elsewhere = post(coordinator, "/bodies/" + otherBoard + "/memberships", assignment(candidate));
        assertThat(elsewhere.status()).isEqualTo(403);
        assertThat(post(coordinator, "/bodies/" + otherBoard + "/memberships/check", assignment(candidate)).status()).isEqualTo(403);
        assertThat(get(coordinator, "/bodies/" + otherBoard + "/memberships").status()).isEqualTo(403);

        Res ended = delete(coordinator, "/bodies/" + ownBoard + "/memberships/" + membershipId
            + "?endDate=" + java.time.LocalDate.now().plusDays(1));
        assertThat(ended.status()).isEqualTo(200);

        // a correction of a mistaken entry stays with BODIES_MANAGE
        Res voided = post(coordinator, "/bodies/" + ownBoard + "/memberships/" + membershipId + "/void",
            Map.of("reason", "test"));
        assertThat(voided.status()).isEqualTo(403);
    }

    @Test
    void aPlainMemberCannotEditAnyComposition() {
        assertThat(post(plain, "/bodies/" + ownBoard + "/memberships", assignment(candidate)).status()).isEqualTo(403);
        assertThat(post(plain, "/bodies/" + ownBoard + "/memberships/check", assignment(candidate)).status()).isEqualTo(403);
        assertThat(get(plain, "/bodies/" + ownBoard + "/access-preview?memberTypeId="
            + memberType(BodyKind.DISTRICT_BOARD, "MEMBER").getId()).status()).isEqualTo(403);
        assertThat(get(plain, "/bodies/" + ownBoard + "/sync").status()).isEqualTo(403);
    }

    @Test
    void theStatuteRulesStillApplyToTheCoordinatorAndNobodyAssignsAFunctionToThemselves() {
        Res self = post(coordinator, "/bodies/" + ownBoard + "/memberships", assignment(coordinator));
        assertThat(self.status()).isEqualTo(422);
        assertThat(self.code()).isEqualTo("SELF_ASSIGNMENT_NOT_ALLOWED");

        // a ZK member may not sit in a ZO at the same time (statute): the rule is reported, not bypassed
        Res incompatible = post(coordinator, "/bodies/" + ownBoard + "/memberships", assignment(zkMember));
        assertThat(incompatible.status()).isEqualTo(422);
        assertThat(incompatible.code()).isEqualTo("INCOMPATIBLE_MEMBERSHIP");
    }

    @Test
    void thePreviewListsWhatTheFunctionBringsFromTheGroupTheGrantsAndTheLinkedResources() {
        TMember admin = organAdmin();
        Res linked = post(admin, "/bodies/" + ownBoard + "/linked-resources",
            Map.of("kind", "SHARED_MAILBOX", "address", "Biuro.Mazowieckie@mlodzirazem.org", "label", "Biuro"));
        assertThat(linked.status()).isEqualTo(201);
        jdbc.update("INSERT INTO chat_channel_bindings (owner_kind, owner_ref, purpose, provider, space_name, display_name_cached) "
            + "VALUES ('BODY', ?, 'GENERAL', 'GOOGLE_CHAT', 'spaces/AAA', 'Okręg Mazowiecki')", Long.toString(ownBoard));

        long coordinatorType = memberType(BodyKind.DISTRICT_BOARD, "COORDINATOR").getId();
        Res preview = get(coordinator, "/bodies/" + ownBoard + "/access-preview?memberTypeId=" + coordinatorType);

        assertThat(preview.status()).isEqualTo(200);
        assertThat(preview.body().path("mainGroup").asText()).isEqualTo("zo.mazowieckie@mlodzirazem.org");
        assertThat(preview.body().path("linkedResources").get(0).path("address").asText())
            .isEqualTo("biuro.mazowieckie@mlodzirazem.org");
        assertThat(preview.body().path("chatSpaces").get(0).path("displayName").asText()).isEqualTo("Okręg Mazowiecki");
        assertThat(preview.body().path("syncMode").asText()).isEqualTo("DISABLED");
        assertThat(preview.body().path("permissions").toString())
            .contains("{\"permission\":\"BODY_COMPOSITION_MANAGE\",\"scope\":\"BODY\"}")
            .contains("\"CONTACT_PERSONAL_DATA_READ\"");

        // a function of another organ is not previewable here
        long zkType = memberType(BodyKind.NATIONAL_BOARD, "MEMBER").getId();
        assertThat(get(coordinator, "/bodies/" + ownBoard + "/access-preview?memberTypeId=" + zkType).status()).isEqualTo(404);
    }

    @Test
    void linkedResourcesAreAdministeredByOrgansAdminOnlyAndValidated() {
        String path = "/bodies/" + ownBoard + "/linked-resources";
        Map<String, Object> mailbox = Map.of("kind", "SHARED_MAILBOX", "address", "biuro@mlodzirazem.org");

        assertThat(post(coordinator, path, mailbox).status()).isEqualTo(403);

        TMember admin = organAdmin();

        assertThat(post(admin, path, mailbox).status()).isEqualTo(201);
        assertThat(post(admin, path, Map.of("kind", "SHARED_MAILBOX", "address", "BIURO@mlodzirazem.org")).status()).isEqualTo(409);
        assertThat(post(admin, path, Map.of("kind", "GOOGLE_GROUP", "address", "not an address")).status()).isEqualTo(400);
        assertThat(post(admin, path, Map.of("kind", "DRIVE_FOLDER", "address", "http://insecure.example")).status()).isEqualTo(400);
        assertThat(post(admin, path, Map.of("kind", "WHATEVER", "address", "a@b.example")).status()).isEqualTo(400);
        assertThat(post(admin, path, Map.of("kind", "DRIVE_FOLDER", "address", "https://drive.google.com/drive/folders/x")).status())
            .isEqualTo(201);

        Res resources = get(coordinator, "/bodies/" + ownBoard + "/resources");
        assertThat(resources.status()).isEqualTo(200);
        assertThat(resources.body().path("linkedResources")).hasSize(2);
        assertThat(get(plain, "/bodies/" + ownBoard + "/resources").status()).isEqualTo(403);

        long id = resources.body().path("linkedResources").get(0).path("id").asLong();
        assertThat(delete(coordinator, path + "/" + id).status()).isEqualTo(403);
        assertThat(delete(admin, path + "/" + id).status()).isEqualTo(204);
        assertThat(delete(admin, path + "/" + id).status()).isEqualTo(404);
        assertThat(auditPayloads("bodysync :: linked-resource-add")).doesNotContain("biuro@").doesNotContain("drive.google");
    }

    @Test
    void afterACommittedChangeTheOrganGetsAStatusAndTheReportShowsWhatWouldBeKept() throws InterruptedException {
        Res assigned = post(coordinator, "/bodies/" + ownBoard + "/memberships", assignment(candidate));
        assertThat(assigned.status()).isEqualTo(201);

        String state = null;
        for (int i = 0; i < 50 && !"DISABLED".equals(state); i++) {
            state = get(coordinator, "/bodies/" + ownBoard + "/sync").body().path("status").path("state").asText();
            Thread.sleep(100);
        }

        Res status = get(coordinator, "/bodies/" + ownBoard + "/sync");
        assertThat(status.body().path("mode").asText()).isEqualTo("DISABLED");
        assertThat(status.body().path("status").path("state").asText()).isEqualTo("DISABLED");

        Res report = post(coordinator, "/bodies/" + ownBoard + "/sync/report", Map.of());
        assertThat(report.status()).isEqualTo(200);
        assertThat(report.body().path("compared").asBoolean()).isFalse();
        List<String> toAdd = new java.util.ArrayList<>();
        report.body().path("groups").get(0).path("toAdd").forEach(n -> toAdd.add(n.asString()));
        assertThat(toAdd).containsExactly("Cora Koordynator", "Kamil Kandydat");

        Res run = post(coordinator, "/bodies/" + ownBoard + "/sync/run", Map.of());
        assertThat(run.status()).isEqualTo(200);
        assertThat(run.body().path("status").path("state").asText()).isEqualTo("DISABLED");
    }
}
