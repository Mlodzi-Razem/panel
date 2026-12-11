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
package org.mlodzirazem.panel.services.panelapi.elections;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.api.v1.ApiTestSupport;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ElectionsApiTest extends ApiTestSupport {
    @Autowired
    ElectionService elections;

    TBody kkw;
    TMember chair;
    TMember vice;
    TMember secretary;
    TMember plain;
    TMember kandydat;

    @BeforeEach
    void setUp() {
        kkw = body("electoral-commission");
        chair = linked(newMember("Cezary", "Przewodniczacy", "mazowieckie"));
        grant(chair, kkw, "CHAIR");
        vice = linked(newMember("Wiktor", "Zastepca", "mazowieckie"));
        grant(vice, kkw, "VICE_CHAIR");
        secretary = linked(newMember("Sylwia", "Sekretarz", "mazowieckie"));
        grant(secretary, kkw, "SECRETARY");
        plain = linked(newMember("Pat", "Plain", "slaskie"));
        kandydat = linked(newMember("Kamil", "Kandydat", "mazowieckie"));

        long chairType = memberType(BodyKind.ELECTORAL_COMMISSION, "CHAIR").getId();
        long viceType = memberType(BodyKind.ELECTORAL_COMMISSION, "VICE_CHAIR").getId();
        jdbc.update("INSERT INTO body_function_grants (member_type_id, permission_type, scope)"
            + " VALUES (?, 'ELECTIONS_MANAGE', 'BODY'), (?, 'ELECTIONS_READ', 'BODY'), (?, 'ELECTIONS_READ', 'BODY')",
            chairType, chairType, viceType);
    }

    @AfterEach
    void cleanElections() {
        jdbc.execute("TRUNCATE TABLE elections CASCADE");
        jdbc.execute("DELETE FROM body_function_grants WHERE permission_type::text LIKE 'ELECTIONS%'");
    }

    private Map<String, Object> creation() {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("title", "Wybory do ZO Mazowieckiego");
        request.put("kind", "BODY");
        request.put("districtBodyId", district("mazowieckie").getId());
        request.put("decisionReference", "KKW/1/2026");

        return request;
    }

    private long create() {
        Res created = post(chair, "/elections", creation());
        assertThat(created.status()).as(created.body().toString()).isEqualTo(201);

        return created.body().path("id").asLong();
    }

    private Map<String, Object> schedule() {
        Instant now = Instant.now();
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("nominationsOpenAt", now.minus(1, ChronoUnit.DAYS).toString());
        request.put("nominationsCloseAt", now.plus(5, ChronoUnit.DAYS).toString());
        request.put("verificationDeadlineAt", now.plus(10, ChronoUnit.DAYS).toString());
        request.put("votingOpenAt", now.plus(11, ChronoUnit.DAYS).toString());
        request.put("votingCloseAt", now.plus(18, ChronoUnit.DAYS).toString());
        request.put("resultsAnnouncementAt", now.plus(19, ChronoUnit.DAYS).toString());

        return request;
    }

    private Map<String, Object> parameters() {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("targetBodyId", board("mazowieckie").getId());
        request.put("seatsToFill", 3);
        request.put("seatsFull", 5);
        request.put("rollDate", LocalDate.now().toString());
        request.put("blankVote", false);

        return request;
    }

    private long prepared() {
        long id = create();

        assertThat(put(chair, "/elections/" + id + "/schedule", schedule()).status()).isEqualTo(200);
        assertThat(put(chair, "/elections/" + id + "/parameters", parameters()).status()).isEqualTo(200);
        assertThat(put(chair, "/elections/" + id + "/trustees",
            Map.of("memberIds", List.of(chair.getId(), vice.getId(), secretary.getId()))).status()).isEqualTo(200);

        return id;
    }

    private Res put(TMember as, String path, Object body) {
        return call(org.springframework.http.HttpMethod.PUT, path, token(sub(as), as.getDomainEmail()), body);
    }

    private Res transition(TMember as, long id, String target) {
        return post(as, "/elections/" + id + "/transitions", Map.of("target", target));
    }

    @Test
    void onlyCommissionMembersCanEnterItsPanel() {
        assertThat(get(chair,"/kkw/access").body().path("manage").asBoolean()).isTrue();
        assertThat(get(plain,"/kkw/access").body().path("read").asBoolean()).isFalse();
        long id=create();
        assertThat(get(plain,"/kkw/admin/"+id).status()).isEqualTo(403);
    }

    @Test
    void electionRequestsRequireAnActiveOrganMandate() {
        assertThat(get(chair, "/kkw/access").body().path("canSubmitRequest").asBoolean()).isTrue();
        assertThat(get(plain, "/kkw/access").body().path("canSubmitRequest").asBoolean()).isFalse();
        assertThat(post(plain, "/kkw/requests", Map.of(
            "commissionId", kkw.getId(), "targetId", board("mazowieckie").getId(),
            "title", "Test", "kind", "BODY", "seats", 1, "schedule", schedule()
        )).status()).isEqualTo(403);
        grant(kandydat, board("mazowieckie"), "MEMBER",
            LocalDate.now().minusYears(2), LocalDate.now().minusYears(1));
        assertThat(get(kandydat, "/kkw/access").body().path("canSubmitRequest").asBoolean()).isFalse();
        grant(plain, board("slaskie"), "MEMBER");
        assertThat(get(plain, "/kkw/access").body().path("canSubmitRequest").asBoolean()).isTrue();
    }

    @Test
    void theQuestionsAreDerivedFromTheParametersAndCannotBeSet() {
        long id = create();

        assertThat(put(chair, "/elections/" + id + "/parameters", parameters()).status()).isEqualTo(200);

        Res refused = put(chair, "/elections/" + id + "/questions", Map.of());
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.code()).isEqualTo("QUESTIONS_DERIVED");

        Res detail = get(chair, "/elections/" + id);
        assertThat(detail.body().path("questions")).hasSize(1);
        assertThat(detail.body().path("questions").get(0).path("seats").asInt()).isEqualTo(3);
    }

    @Test
    void anOrganOutsideTheElectedOnesIsRefusedAndTheOrganIsFixedAfterTheDraft() {
        long id = create();
        Map<String, Object> request = parameters();
        request.put("targetBodyId", body("national-board").getId());
        request.put("seatsFull", 7);

        Res notElected = put(chair, "/elections/" + id + "/parameters", request);
        assertThat(notElected.status()).isEqualTo(422);
        assertThat(notElected.code()).isEqualTo("TARGET_BODY_NOT_ELECTED");

        long prepared = prepared();
        assertThat(transition(chair, prepared, "NOMINATIONS_OPEN").status()).isEqualTo(200);

        Map<String, Object> change = parameters();
        change.put("seatsToFill", 2);
        change.put("reason", "korekta");
        change.put("decisionReference", "KKW/9/2026");

        Res fixed = put(chair, "/elections/" + prepared + "/parameters", change);
        assertThat(fixed.status()).isEqualTo(409);
        assertThat(fixed.code()).isEqualTo("ELECTION_NOT_DRAFT");
    }

    @Test
    void theCatalogueDeclaresTheThreePermissions() {
        assertThat(jdbc.queryForList("SELECT e.enumlabel FROM pg_enum e JOIN pg_type t ON t.oid = e.enumtypid"
            + " WHERE t.typname = 'permission_type' AND e.enumlabel LIKE 'ELECTIONS%'", String.class))
            .containsExactlyInAnyOrder("ELECTIONS_READ", "ELECTIONS_MANAGE", "ELECTIONS_TRUSTEE");
    }

    @Test
    void withoutThePermissionNothingIsVisibleOrAllowed() {
        assertThat(post(plain, "/elections", creation()).status()).isEqualTo(403);
        assertThat(post(vice, "/elections", creation()).status()).isEqualTo(403);
        assertThat(get(plain, "/elections").status()).isEqualTo(200);
        assertThat(get(plain, "/elections").body()).isEmpty();

        long id = create();

        assertThat(get(plain, "/elections").body()).isEmpty();
        assertThat(get(plain, "/elections/" + id).status()).isEqualTo(403);
        assertThat(get(plain, "/elections/" + id + "/events").status()).isEqualTo(403);
        assertThat(get(plain, "/elections/" + id + "/candidacies").status()).isEqualTo(403);
    }

    @Test
    void theCommissionIsAScopeNotAGlobalRight() {
        Map<String, Object> request = creation();
        request.put("kkwBodyId", body("national-board").getId());

        assertThat(post(chair, "/elections", request).status()).isEqualTo(403);
    }

    @Test
    void aReaderSeesButCannotChange() {
        long id = create();

        assertThat(get(vice, "/elections").body()).hasSize(1);
        Res detail = get(vice, "/elections/" + id);
        assertThat(detail.status()).isEqualTo(200);
        assertThat(detail.body().path("access").path("canManage").asBoolean()).isFalse();
        assertThat(get(chair, "/elections/" + id).body().path("access").path("canManage").asBoolean()).isTrue();
        assertThat(get(vice, "/elections/" + id + "/events").status()).isEqualTo(200);

        assertThat(patch(vice, "/elections/" + id, Map.of("title", "Inny")).status()).isEqualTo(403);
        assertThat(put(vice, "/elections/" + id + "/schedule", schedule()).status()).isEqualTo(403);
        assertThat(put(vice, "/elections/" + id + "/questions", Map.of()).status()).isEqualTo(403);
        assertThat(put(vice, "/elections/" + id + "/trustees", Map.of("memberIds", List.of(1, 2, 3))).status())
            .isEqualTo(403);
        assertThat(transition(vice, id, "NOMINATIONS_OPEN").status()).isEqualTo(403);
    }

    @Test
    void theManagerPreparesTheElectionAndErrorsHaveStableCodes() {
        long id = create();

        Res patched = patch(chair, "/elections/" + id, Map.of("title", "Wybory uzupelniajace"));
        assertThat(patched.status()).isEqualTo(200);
        assertThat(patched.body().path("title").asString()).isEqualTo("Wybory uzupelniajace");

        Res early = transition(chair, id, "NOMINATIONS_OPEN");
        assertThat(early.status()).isEqualTo(422);
        assertThat(early.code()).isEqualTo("SCHEDULE_INCOMPLETE");

        Map<String, Object> reversed = schedule();
        reversed.put("votingCloseAt", Instant.now().minus(3, ChronoUnit.DAYS).toString());
        Res badSchedule = put(chair, "/elections/" + id + "/schedule", reversed);
        assertThat(badSchedule.status()).isEqualTo(422);
        assertThat(badSchedule.code()).isEqualTo("SCHEDULE_ORDER_INVALID");

        Res twoTrustees = put(chair, "/elections/" + id + "/trustees",
            Map.of("memberIds", List.of(chair.getId(), vice.getId())));
        assertThat(twoTrustees.status()).isEqualTo(422);
        assertThat(twoTrustees.code()).isEqualTo("TRUSTEES_COUNT_INVALID");

        Res notAMember = put(chair, "/elections/" + id + "/trustees",
            Map.of("memberIds", List.of(chair.getId(), vice.getId(), plain.getId())));
        assertThat(notAMember.status()).isEqualTo(422);
        assertThat(notAMember.code()).isEqualTo("TRUSTEE_NOT_COMMISSION_MEMBER");

        Res missingKind = post(chair, "/elections", Map.of("kkwBodyId", kkw.getId()));
        assertThat(missingKind.status()).isEqualTo(400);

        assertThat(get(chair, "/elections/999999").status()).isEqualTo(404);
    }

    @Test
    void lanternContentCanBeApprovedBeforeCandidacyButIsNotPublishedUntilAcceptance() {
        long id = prepared();
        assertThat(transition(chair, id, "NOMINATIONS_OPEN").status()).isEqualTo(200);
        long question = elections.questions(id).getFirst().id();
        String portal = "/kkw/portal/" + id;
        assertThat(post(kandydat, portal + "/apply",
            Map.of("questionId", question, "parityGroup", "FEMALE", "content", "Treść testowa", "consent", true)).status())
            .isEqualTo(200);
        long candidacy = elections.candidacies(id).getFirst().id();
        Res admin = get(chair, "/kkw/admin/" + id);
        assertThat(admin.status()).isEqualTo(200);
        assertThat(admin.body().path("lanternReviewOpen").asBoolean()).isTrue();
        assertThat(admin.body().path("canManageLanterns").asBoolean()).isTrue();
        Res reader = get(vice, "/kkw/admin/" + id);
        assertThat(reader.status()).isEqualTo(200);
        assertThat(reader.body().path("canManageLanterns").asBoolean()).isFalse();
        long version = admin.body().path("lanterns").get(0).path("id").asLong();
        String decisionPath = "/kkw/admin/" + id + "/lantern/" + candidacy + "/" + version;

        assertThat(post(vice, decisionPath, Map.of("approve", true)).status()).isEqualTo(403);
        assertThat(post(chair, decisionPath, Map.of("approve", true)).status()).isEqualTo(200);
        assertThat(post(chair, decisionPath, Map.of("approve", true)).status()).isEqualTo(409);
        assertThat(get(kandydat, portal).body().path("own").get(0).path("versions").get(0).path("status").asString())
            .isEqualTo("APPROVED");
        assertThat(get(plain, portal).body().path("candidates")).isEmpty();
        assertThat(transition(chair, id, "VERIFICATION").status()).isEqualTo(200);
        assertThat(post(chair, "/elections/" + id + "/candidacies/" + candidacy + "/verification",
            Map.of("decision", "ACCEPTED", "decisionReference", "KKW/2/2026")).status()).isEqualTo(200);
        assertThat(get(plain, portal).body().path("candidates").get(0).path("lantern").asString())
            .isEqualTo("Treść testowa");
    }

    @Test
    void theFullFlowRunsThroughTheApi() {
        long id = prepared();

        Res opened = transition(chair, id, "NOMINATIONS_OPEN");
        assertThat(opened.status()).isEqualTo(200);
        assertThat(opened.body().path("state").asString()).isEqualTo("NOMINATIONS_OPEN");

        long question = elections.questions(id).getFirst().id();
        Res foreign = post(plain, "/elections/" + id + "/candidacies",
            Map.of("questionId", question, "candidateMemberId", kandydat.getId(), "parityGroup", "FEMALE"));
        assertThat(foreign.status()).isEqualTo(403);
        assertThat(foreign.code()).isEqualTo("CANDIDACY_SELF_ONLY");

        Res undeclared = post(kandydat, "/elections/" + id + "/candidacies",
            Map.of("questionId", question, "candidateMemberId", kandydat.getId()));
        assertThat(undeclared.status()).isEqualTo(422);
        assertThat(undeclared.code()).isEqualTo("PARITY_DECLARATION_REQUIRED");

        Res submitted = post(kandydat, "/elections/" + id + "/candidacies",
            Map.of("questionId", question, "candidateMemberId", kandydat.getId(), "parityGroup", "FEMALE"));
        assertThat(submitted.status()).as(submitted.body().toString()).isEqualTo(201);
        assertThat(submitted.body().path("consentAt").isNull()).isFalse();
        long candidacy = submitted.body().path("id").asLong();

        assertThat(post(kandydat, "/elections/" + id + "/candidacies/" + candidacy + "/consent", Map.of()).status())
            .isEqualTo(409);
        assertThat(elections.events(id)).extracting(ElectionEvent::type)
            .contains("CANDIDACY_SUBMITTED", "CANDIDACY_CONSENTED");

        assertThat(transition(chair, id, "VERIFICATION").status()).isEqualTo(200);

        Map<String, Object> decision = Map.of("decision", "ACCEPTED", "decisionReference", "KKW/2/2026");
        assertThat(post(vice, "/elections/" + id + "/candidacies/" + candidacy + "/verification", decision).status())
            .isEqualTo(403);
        Res verified = post(chair, "/elections/" + id + "/candidacies/" + candidacy + "/verification", decision);
        assertThat(verified.status()).isEqualTo(200);
        assertThat(verified.body().path("decision").asString()).isEqualTo("ACCEPTED");
        assertThat(post(chair, "/elections/" + id + "/candidacies/" + candidacy + "/verification", decision).status())
            .isEqualTo(409);

        assertThat(transition(chair, id, "READY").status()).isEqualTo(422);
        assertThat(post(chair, "/elections/" + id + "/roll", Map.of("decisionReference", "KKW/3/2026")).status())
            .isEqualTo(201);
        assertThat(transition(chair, id, "READY").status()).isEqualTo(200);
        assertThat(transition(chair, id, "VOTING").status()).isEqualTo(422);

        Res events = get(vice, "/elections/" + id + "/events");
        assertThat(events.body()).hasSizeGreaterThan(8);
        assertThat(events.body().toString()).contains("Kamil Kandydat").doesNotContain("example.org");
        assertThat(get(vice, "/elections/" + id + "/candidacies").body()).hasSize(1);
    }

    @Test
    void aVoterSeesTheElectionOnlyOutsideDraftAndOnlyTheReadOnlyParts() {
        long id = prepared();

        assertThat(get(kandydat, "/elections").body()).isEmpty();
        assertThat(get(kandydat, "/elections/" + id).status()).isEqualTo(403);

        assertThat(transition(chair, id, "NOMINATIONS_OPEN").status()).isEqualTo(200);

        assertThat(get(kandydat, "/elections").body()).hasSize(1);
        Res detail = get(kandydat, "/elections/" + id);
        assertThat(detail.status()).isEqualTo(200);
        assertThat(detail.body().path("access").path("commission").asBoolean()).isFalse();
        assertThat(detail.body().path("election").path("ballotMode").isMissingNode()
            || detail.body().path("election").path("ballotMode").isNull()).isTrue();
        jdbc.update("UPDATE elections SET ballot_mode = 'ACCEPTANCE' WHERE id = ?", id);
        assertThat(get(kandydat, "/elections/" + id).body().path("election").path("ballotMode").asString()).isEqualTo("ACCEPTANCE");
        assertThat(detail.body().path("access").path("canManage").asBoolean()).isFalse();
        assertThat(get(chair, "/elections/" + id).body().path("access").path("commission").asBoolean()).isTrue();
        assertThat(get(kandydat, "/elections/" + id + "/candidacies").status()).isEqualTo(200);
        assertThat(get(kandydat, "/elections/" + id + "/result").status()).isEqualTo(200);

        assertThat(get(kandydat, "/elections/" + id + "/events").status()).isEqualTo(403);
        assertThat(get(kandydat, "/elections/" + id + "/parity").status()).isEqualTo(403);
        assertThat(transition(kandydat, id, "VERIFICATION").status()).isEqualTo(403);

        assertThat(get(plain, "/elections").body()).isEmpty();
        assertThat(get(plain, "/elections/" + id).status()).isEqualTo(403);
        assertThat(get(plain, "/elections/" + id + "/candidacies").status()).isEqualTo(403);

        assertThat(post(chair, "/elections/" + id + "/transitions",
            Map.of("target", "CANCELLED", "reason", "Test", "decisionReference", "KKW/9/2026")).status())
            .isEqualTo(200);
        assertThat(get(kandydat, "/elections").body()).isEmpty();
        assertThat(get(kandydat, "/elections/" + id).status()).isEqualTo(403);
    }
}
