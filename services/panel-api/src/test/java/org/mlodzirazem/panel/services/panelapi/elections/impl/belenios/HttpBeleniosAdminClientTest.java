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
package org.mlodzirazem.panel.services.panelapi.elections.impl.belenios;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.stubbing.Scenario;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.put;
import static com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HttpBeleniosAdminClientTest {
    private static final String PASSWORD = "s3cret-pass";
    private static final String UUID = "u1";

    private static WireMockServer server;
    private static SettableClock clock;

    @BeforeAll
    static void start() {
        server = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        server.start();
    }

    @AfterAll
    static void stop() {
        server.stop();
    }

    @BeforeEach
    void reset() {
        server.resetAll();
        clock = new SettableClock(Instant.ofEpochSecond(1899990000L));
        stubLogin();
    }

    private static void stubLogin() {
        server.stubFor(post(urlEqualTo("/api/login/panel"))
            .withRequestBody(equalToJson("{\"username\":\"admin\",\"password\":\"" + PASSWORD + "\"}"))
            .willReturn(okJson(BeleniosFixtures.text("login.json"))));
    }

    private static HttpBeleniosAdminClient client() {
        BeleniosProperties properties = new BeleniosProperties(true, "http://localhost:" + server.port() + "/", "panel",
            "admin", PASSWORD);

        return new HttpBeleniosAdminClient(
            RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory()).build(), properties, clock);
    }

    private static String sha(String text) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));

        return Base64.getEncoder().withoutPadding().encodeToString(digest);
    }

    @Test
    void loginCachesTokenUntilMarginBeforeExpiration() {
        server.stubFor(get(urlEqualTo("/api/elections/u1/draft/status"))
            .withHeader("Authorization", equalTo("Bearer tok-1"))
            .willReturn(okJson(BeleniosFixtures.text("draft-status.json"))));
        HttpBeleniosAdminClient client = client();

        client.draftStatus(UUID);
        client.draftStatus(UUID);
        server.verify(1, postRequestedFor(urlEqualTo("/api/login/panel")));

        clock.set(Instant.ofEpochSecond(1899999950L));
        client.draftStatus(UUID);
        server.verify(2, postRequestedFor(urlEqualTo("/api/login/panel")));
    }

    @Test
    void renewsTokenOnceAfter401() {
        server.resetAll();
        server.stubFor(post(urlEqualTo("/api/login/panel"))
            .inScenario("login").whenScenarioStateIs(Scenario.STARTED)
            .willReturn(okJson("{\"token\":\"tok-1\",\"expiration\":1900000000.0}"))
            .willSetStateTo("second"));
        server.stubFor(post(urlEqualTo("/api/login/panel"))
            .inScenario("login").whenScenarioStateIs("second")
            .willReturn(okJson("{\"token\":\"tok-2\",\"expiration\":1900000000.0}")));
        server.stubFor(get(urlEqualTo("/api/elections/u1/draft/status"))
            .withHeader("Authorization", equalTo("Bearer tok-1"))
            .willReturn(aResponse().withStatus(401)));
        server.stubFor(get(urlEqualTo("/api/elections/u1/draft/status"))
            .withHeader("Authorization", equalTo("Bearer tok-2"))
            .willReturn(okJson(BeleniosFixtures.text("draft-status.json"))));

        BeleniosAdminClient.DraftStatus status = client().draftStatus(UUID);

        assertThat(status.numVoters()).isEqualTo(3);
        assertThat(status.credentialsReady()).isTrue();
        assertThat(status.trusteesReady()).isFalse();
        assertThat(status.trusteesSetupStep()).isEqualTo(2);
        assertThat(status.restrictedModeError()).isEqualTo("NoThreshold");
        server.verify(2, postRequestedFor(urlEqualTo("/api/login/panel")));
        server.verify(2, getRequestedFor(urlEqualTo("/api/elections/u1/draft/status")));
    }

    @Test
    void generatesTheCredentialsWithAnEmptyJsonArray() {
        server.stubFor(post(urlEqualTo("/api/elections/u1/draft/credentials/public"))
            .willReturn(okJson("{}")));

        client().generateCredentials(UUID);

        server.verify(1, postRequestedFor(urlEqualTo("/api/elections/u1/draft/credentials/public"))
            .withHeader("Authorization", equalTo("Bearer tok-1"))
            .withRequestBody(equalToJson("[]")));
    }

    @Test
    void readsWhetherThePrivateCredentialsWereDownloaded() {
        server.stubFor(get(urlEqualTo("/api/elections/u1/draft/status"))
            .willReturn(okJson(BeleniosFixtures.text("draft-status.json"))));

        assertThat(client().draftStatus(UUID).privateCredentialsDownloaded()).isFalse();

        server.stubFor(get(urlEqualTo("/api/elections/u1/draft/status"))
            .willReturn(okJson(BeleniosFixtures.text("draft-status.json")
                                              .replace("\"private_credentials_downloaded\": false",
                                                  "\"private_credentials_downloaded\": true"))));

        assertThat(client().draftStatus(UUID).privateCredentialsDownloaded()).isTrue();
    }

    @Test
    void persistent401FailsAfterOneRetryWithoutLeakingSecrets() {
        server.stubFor(get(urlEqualTo("/api/elections/u1/draft/status")).willReturn(aResponse().withStatus(401)));

        assertThatThrownBy(() -> client().draftStatus(UUID))
            .isInstanceOfSatisfying(BeleniosApiException.class, e -> {
                assertThat(e.status()).isEqualTo(401);
                assertThat(e.getMessage()).doesNotContain(PASSWORD).doesNotContain("tok-1");
            });
        server.verify(2, getRequestedFor(urlEqualTo("/api/elections/u1/draft/status")));
    }

    @Test
    void loginFailureHasNoPasswordInMessage() {
        server.resetAll();
        server.stubFor(post(urlEqualTo("/api/login/panel")).willReturn(aResponse().withStatus(401)));

        assertThatThrownBy(() -> client().login())
            .isInstanceOfSatisfying(BeleniosApiException.class, e -> {
                assertThat(e.status()).isEqualTo(401);
                assertThat(e.getMessage()).doesNotContain(PASSWORD).doesNotContain("admin");
                assertThat(e.toString()).doesNotContain(PASSWORD);
            });
    }

    @Test
    void unreachableServerMapsToStatusZeroWithoutPassword() {
        BeleniosProperties properties = new BeleniosProperties(true, "http://localhost:1", "panel", "admin", PASSWORD);
        HttpBeleniosAdminClient client = new HttpBeleniosAdminClient(
            RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory()).build(), properties, clock);

        assertThatThrownBy(client::login)
            .isInstanceOfSatisfying(BeleniosApiException.class, e -> {
                assertThat(e.status()).isEqualTo(BeleniosApiException.STATUS_UNREACHABLE);
                assertThat(e.getMessage()).doesNotContain(PASSWORD);
            });
    }

    @Test
    void mapsErrorCodesWithoutArguments() {
        server.stubFor(post(urlEqualTo("/api/elections/u1/draft"))
            .willReturn(aResponse().withStatus(400).withHeader("Content-Type", "application/json")
                .withBody(BeleniosFixtures.text("error-validation.json"))));
        server.stubFor(put(urlEqualTo("/api/elections/u1/draft/voters"))
            .willReturn(aResponse().withStatus(400).withHeader("Content-Type", "application/json")
                .withBody(BeleniosFixtures.text("error-generic.json"))));
        HttpBeleniosAdminClient client = client();

        assertThatThrownBy(() -> client.validateDraft(UUID, null))
            .isInstanceOfSatisfying(BeleniosApiException.class, e -> {
                assertThat(e.status()).isEqualTo(400);
                assertThat(e.errorCode()).isEqualTo("ValidationError:MissingBilling");
            });
        assertThatThrownBy(() -> client.putDraftVoters(UUID, List.of(new BeleniosAdminClient.Voter("a@b.c", null, null)), null))
            .isInstanceOfSatisfying(BeleniosApiException.class, e -> {
                assertThat(e.errorCode()).isEqualTo("GenericError");
                assertThat(e.getMessage()).doesNotContain("anna").doesNotContain("@");
            });
    }

    @Test
    void precondition412IsReported() {
        server.stubFor(put(urlEqualTo("/api/elections/u1/draft")).willReturn(aResponse().withStatus(412)));

        assertThatThrownBy(() -> client().putDraft(UUID, BeleniosFixtures.json("draft.json"), "stale"))
            .isInstanceOfSatisfying(BeleniosApiException.class, e -> assertThat(e.status()).isEqualTo(412));
    }

    @Test
    void aDraftWithoutOwnersIsOwnedByTheAdministratorAccount() {
        server.stubFor(get(urlEqualTo("/api/account")).willReturn(okJson("{\"id\":706,\"name\":\"panel\"}")));
        server.stubFor(post(urlEqualTo("/api/elections")).willReturn(okJson("\"uuid-abc\"")));
        HttpBeleniosAdminClient client = client();
        JsonNode draft = JsonMapper.builder().build().readTree("{\"version\":1,\"owners\":[],\"booth\":2}");

        assertThat(client.createDraft(draft)).isEqualTo("uuid-abc");
        assertThat(client.createDraft(draft)).isEqualTo("uuid-abc");

        server.verify(2, postRequestedFor(urlEqualTo("/api/elections"))
            .withRequestBody(equalToJson("{\"version\":1,\"owners\":[706],\"booth\":2}")));
        server.verify(1, getRequestedFor(urlEqualTo("/api/account")));
        assertThat(draft.path("owners").isEmpty()).isTrue();
    }

    @Test
    void anInvalidFieldIsNamedInTheErrorCode() {
        server.stubFor(post(urlEqualTo("/api/elections")).willReturn(aResponse().withStatus(400)
            .withHeader("Content-Type", "application/json")
            .withBody("{\"code\":400,\"status\":\"Bad Request\",\"error\":[\"Invalid\",\"owners\"]}")));

        assertThatThrownBy(() -> client().createDraft(BeleniosFixtures.json("draft.json")))
            .isInstanceOfSatisfying(BeleniosApiException.class, e -> assertThat(e.errorCode()).isEqualTo("Invalid:owners"));
    }

    @Test
    void draftCreateReadAndWriteWithIfMatch() throws Exception {
        String draft = BeleniosFixtures.text("draft.json");
        server.stubFor(post(urlEqualTo("/api/elections"))
            .withHeader("Authorization", equalTo("Bearer tok-1"))
            .willReturn(okJson("\"uuid-abc\"")));
        server.stubFor(get(urlEqualTo("/api/elections/u1/draft")).willReturn(okJson(draft)));
        server.stubFor(put(urlEqualTo("/api/elections/u1/draft")).willReturn(okJson("{}")));
        HttpBeleniosAdminClient client = client();

        assertThat(client.createDraft(BeleniosFixtures.json("draft.json"))).isEqualTo("uuid-abc");
        server.verify(postRequestedFor(urlEqualTo("/api/elections")).withRequestBody(equalToJson(draft)));

        BeleniosAdminClient.Versioned<JsonNode> loaded = client.draft(UUID);

        assertThat(loaded.value().path("questions").path("name").asString()).isEqualTo("Wybory testowe");
        assertThat(loaded.value().path("questions").path("credential_authority").asString()).isEqualTo("Przewodniczacy KKW");
        assertThat(loaded.value().path("authentication").get(0).asString()).isEqualTo("Configured");
        assertThat(loaded.version()).isEqualTo(sha(draft));

        client.putDraft(UUID, loaded.value(), loaded.version());
        server.verify(putRequestedFor(urlEqualTo("/api/elections/u1/draft"))
            .withHeader("If-Match", equalTo(sha(draft)))
            .withRequestBody(equalToJson(draft)));
    }

    @Test
    void votersAreReadFromObjectsAndPlainRowsAndWritten() {
        server.stubFor(get(urlEqualTo("/api/elections/u1/draft/voters")).willReturn(okJson(BeleniosFixtures.text("voters.json"))));
        server.stubFor(put(urlEqualTo("/api/elections/u1/draft/voters")).willReturn(okJson("{}")));
        HttpBeleniosAdminClient client = client();

        List<BeleniosAdminClient.Voter> voters = client.draftVoters(UUID).value();

        assertThat(voters).containsExactly(
            new BeleniosAdminClient.Voter("anna.nowak@example.org", "anna.nowak", 1L),
            new BeleniosAdminClient.Voter("jan.kowal@example.org", "jan.kowal", 2L),
            new BeleniosAdminClient.Voter(null, "ewa.lis", null));
        assertThat(voters.toString()).doesNotContain("anna").doesNotContain("jan");

        client.putDraftVoters(UUID, voters, "etag-1");
        server.verify(putRequestedFor(urlEqualTo("/api/elections/u1/draft/voters"))
            .withHeader("If-Match", equalTo("etag-1"))
            .withRequestBody(equalToJson("[{\"address\":\"anna.nowak@example.org\",\"login\":\"anna.nowak\",\"weight\":1},"
                + "{\"address\":\"jan.kowal@example.org\",\"login\":\"jan.kowal\",\"weight\":2},{\"login\":\"ewa.lis\"}]")));
    }

    @Test
    void trusteesAreReadAndManaged() {
        server.stubFor(get(urlEqualTo("/api/elections/u1/draft/trustees"))
            .willReturn(okJson(BeleniosFixtures.text("draft-trustees-threshold.json"))));
        server.stubFor(post(urlEqualTo("/api/elections/u1/draft/trustees")).willReturn(okJson("{}")));
        server.stubFor(delete(urlPathMatching("/api/elections/u1/draft/trustees/t1(%40|@)example\\.org")).willReturn(okJson("{}")));
        HttpBeleniosAdminClient client = client();

        BeleniosAdminClient.DraftTrustees trustees = client.draftTrustees(UUID).value();

        assertThat(trustees.mode()).isEqualTo(BeleniosAdminClient.TrusteesMode.THRESHOLD);
        assertThat(trustees.threshold()).isEqualTo(2);
        assertThat(trustees.trustees()).hasSize(3);
        assertThat(trustees.trustees().get(0).name()).isEqualTo("kkw-1");
        assertThat(trustees.trustees().get(0).state()).isEqualTo(1);
        assertThat(trustees.trustees().get(1).state()).isNull();
        assertThat(trustees.trustees().get(0).token()).isEqualTo("secret-token-1");
        assertThat(trustees.trustees().toString()).doesNotContain("secret-token");

        client.addTrustee(UUID, "t4@example.org", "kkw-4", null);
        client.setTrusteesThreshold(UUID, 2, null);
        client.setTrusteesBasic(UUID, null);
        client.resetTrustees(UUID, null);
        client.deleteTrustee(UUID, "t1@example.org", "tag");

        server.verify(postRequestedFor(urlEqualTo("/api/elections/u1/draft/trustees"))
            .withRequestBody(equalToJson("[\"Add\",{\"address\":\"t4@example.org\",\"name\":\"kkw-4\"}]")));
        server.verify(postRequestedFor(urlEqualTo("/api/elections/u1/draft/trustees"))
            .withRequestBody(equalToJson("[\"SetThreshold\",2]")));
        server.verify(postRequestedFor(urlEqualTo("/api/elections/u1/draft/trustees")).withRequestBody(equalTo("\"SetBasic\"")));
        server.verify(postRequestedFor(urlEqualTo("/api/elections/u1/draft/trustees")).withRequestBody(equalTo("\"Reset\"")));
        server.verify(deleteRequestedFor(urlPathMatching("/api/elections/u1/draft/trustees/t1(%40|@)example\\.org"))
            .withHeader("If-Match", equalTo("tag")));
    }

    @Test
    void draftIsValidatedAndOpenedWithAdminRequests() {
        server.stubFor(post(urlEqualTo("/api/elections/u1/draft")).willReturn(okJson("{}")));
        server.stubFor(post(urlEqualTo("/api/elections/u1")).willReturn(okJson("{}")));
        HttpBeleniosAdminClient client = client();

        client.validateDraft(UUID, null);
        client.adminRequest(UUID, BeleniosAdminClient.AdminAction.CLOSE, null);
        client.adminRequest(UUID, BeleniosAdminClient.AdminAction.COMPUTE_ENCRYPTED_TALLY, null);
        client.adminRequest(UUID, BeleniosAdminClient.AdminAction.RELEASE_TALLY, null);
        client.adminRequest(UUID, BeleniosAdminClient.AdminAction.ARCHIVE, null);
        client.adminRequest(UUID, BeleniosAdminClient.AdminAction.OPEN, null);

        server.verify(postRequestedFor(urlEqualTo("/api/elections/u1/draft")).withRequestBody(equalTo("\"ValidateElection\"")));

        for (String wire : List.of("Close", "ComputeEncryptedTally", "ReleaseTally", "Archive", "Open")) {
            server.verify(postRequestedFor(urlEqualTo("/api/elections/u1")).withRequestBody(equalTo("\"" + wire + "\"")));
        }
    }

    @Test
    void automaticDatesRoundTrip() {
        server.stubFor(get(urlEqualTo("/api/elections/u1/automatic-dates")).willReturn(okJson(BeleniosFixtures.text("auto-dates.json"))));
        server.stubFor(put(urlEqualTo("/api/elections/u1/automatic-dates")).willReturn(okJson("{}")));
        HttpBeleniosAdminClient client = client();

        BeleniosAdminClient.AutoDates dates = client.autoDates(UUID).value();

        assertThat(dates.open()).isEqualTo(Instant.ofEpochSecond(1900000000L));
        assertThat(dates.close()).isEqualTo(Instant.ofEpochMilli(1900086400500L));
        assertThat(dates.publish()).isEqualTo(Instant.ofEpochSecond(1900090000L));
        assertThat(dates.gracePeriod()).isNull();

        client.putAutoDates(UUID, new BeleniosAdminClient.AutoDates(dates.open(), null, dates.publish(), null), null);
        server.verify(putRequestedFor(urlEqualTo("/api/elections/u1/automatic-dates"))
            .withRequestBody(equalToJson("{\"open\":1900000000.0,\"publish\":1900090000.0}")));
    }

    @Test
    void electionStatusIsParsed() {
        server.stubFor(get(urlEqualTo("/api/elections/u1")).willReturn(okJson(BeleniosFixtures.text("election-status.json"))));

        BeleniosAdminClient.ElectionStatus status = client().electionStatus(UUID).value();

        assertThat(status.phase()).isEqualTo(BeleniosAdminClient.ElectionPhase.CLOSED);
        assertThat(status.sealed()).isFalse();
        assertThat(status.autoDeleteDate()).isEqualTo(Instant.ofEpochSecond(1950000000L));
        assertThat(status.autoArchiveDate()).isNull();
    }

    @Test
    void publicTrusteesRootsObjectsAndResultAreRead() {
        server.stubFor(get(urlEqualTo("/api/elections/u1/trustees"))
            .willReturn(okJson(BeleniosFixtures.text("trustees-threshold-2-of-3.json"))));
        server.stubFor(get(urlEqualTo("/api/elections/u1/roots")).willReturn(okJson(BeleniosFixtures.text("roots.json"))));
        server.stubFor(get(urlEqualTo("/api/elections/u1/objects/ddd")).willReturn(okJson(BeleniosFixtures.text("result.json"))));
        HttpBeleniosAdminClient client = client();

        assertThat(BeleniosSetupGuard.check(client.trustees(UUID), 3, 2)).isEmpty();

        BeleniosAdminClient.Roots roots = client.roots(UUID);

        assertThat(roots.setupData()).isEqualTo("aaa");
        assertThat(roots.lastBallotEvent()).isEqualTo("bbb");
        assertThat(roots.encryptedTally()).isEqualTo("ccc");
        assertThat(roots.lastShuffleEvent()).isNull();
        assertThat(roots.lastPdEvent()).isNull();
        assertThat(roots.result()).isEqualTo("ddd");

        JsonNode result = client.result(UUID);

        assertThat(result).isNotNull();
        assertThat(result.path("result").get(0).get(0).asInt()).isEqualTo(3);
        assertThat(client.object(UUID, "ddd")).isEqualTo(result);
    }

    @Test
    void resultIsNullBeforeTallyIsReleased() {
        server.stubFor(get(urlEqualTo("/api/elections/u1/roots")).willReturn(okJson("{\"setup_data\":\"aaa\"}")));

        assertThat(client().result(UUID)).isNull();
    }

    @Test
    void partialDecryptionsHideTokensInToString() {
        server.stubFor(get(urlEqualTo("/api/elections/u1/partial-decryptions"))
            .willReturn(okJson(BeleniosFixtures.text("partial-decryptions.json"))));

        BeleniosAdminClient.PartialDecryptions decryptions = client().partialDecryptions(UUID);

        assertThat(decryptions.threshold()).isEqualTo(2);
        assertThat(decryptions.trustees()).hasSize(2);
        assertThat(decryptions.trustees().get(0).done()).isTrue();
        assertThat(decryptions.trustees().get(1).done()).isFalse();
        assertThat(decryptions.trustees().get(0).token()).isEqualTo("pd-secret-1");
        assertThat(decryptions.toString()).doesNotContain("pd-secret").doesNotContain("example.org");
    }

    @Test
    void votedLoginsAreLowercasedAndRecordsNotExposed() {
        server.stubFor(get(urlEqualTo("/api/elections/u1/records")).willReturn(okJson(BeleniosFixtures.text("records.json"))));

        assertThat(client().votedLogins(UUID)).containsExactlyInAnyOrder("anna.nowak", "jan.kowal");
    }

    @Test
    void malformedResponseIsReported() {
        server.stubFor(get(urlEqualTo("/api/elections/u1/roots")).willReturn(okJson("not json")));

        assertThatThrownBy(() -> client().roots(UUID))
            .isInstanceOfSatisfying(BeleniosApiException.class,
                e -> assertThat(e.status()).isEqualTo(BeleniosApiException.STATUS_MALFORMED));
    }

    @Test
    void tokenToStringIsMasked() {
        BeleniosAdminClient.AuthToken token = client().login();

        assertThat(token.token()).isEqualTo("tok-1");
        assertThat(token.toString()).doesNotContain("tok-1");
        assertThat(token.expiration()).isEqualTo(Instant.ofEpochSecond(1900000000L));
    }

    @Test
    void disabledClientRejectsEveryCall() {
        BeleniosAdminClient disabled = DisabledBeleniosAdminClient.create();

        assertThatThrownBy(() -> disabled.draftStatus(UUID))
            .isInstanceOfSatisfying(RuleViolationException.class, e -> assertThat(e.getCode()).isEqualTo("BELENIOS_DISABLED"));
        assertThatThrownBy(disabled::login).isInstanceOf(RuleViolationException.class);
        assertThatThrownBy(() -> disabled.votedLogins(UUID)).isInstanceOf(RuleViolationException.class);
        assertThat(disabled.toString()).isNotBlank();
    }

    @Test
    void propertiesRequireCredentialsOnlyWhenEnabledAndMaskPassword() {
        assertThat(new BeleniosProperties(false, "", "", "", "").adminService()).isEqualTo("panel");
        assertThatThrownBy(() -> new BeleniosProperties(true, "http://x", "panel", "admin", ""))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageNotContaining(PASSWORD);
        assertThat(new BeleniosProperties(true, "http://x", "panel", "admin", PASSWORD).toString()).doesNotContain(PASSWORD);
    }

    private static final class SettableClock extends Clock {
        private Instant instant;

        SettableClock(Instant instant) {
            this.instant = instant;
        }

        void set(Instant value) {
            this.instant = value;
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
