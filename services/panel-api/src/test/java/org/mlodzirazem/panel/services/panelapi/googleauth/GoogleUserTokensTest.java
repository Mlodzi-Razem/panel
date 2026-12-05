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

package org.mlodzirazem.panel.services.panelapi.googleauth;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import java.util.List;
import java.util.Set;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
    properties = {
        "management.server.port=0",
        "panel.identity.google.client-id=test-client.apps.googleusercontent.com",
        "panel.google-oauth.enabled=true",
        "panel.google-oauth.client-secret=test-client-secret",
        "panel.google-oauth.token-keys[1]=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "panel.google-oauth.current-key-version=1"
    }
)
@PostgresTest
@RecordApplicationEvents
class GoogleUserTokensTest extends DomainTestSupport {
    static final WireMockServer GOOGLE = new WireMockServer(options().dynamicPort());

    static {
        GOOGLE.start();
    }

    @DynamicPropertySource
    static void fakeGoogle(DynamicPropertyRegistry registry) {
        registry.add("panel.google-oauth.token-url", () -> GOOGLE.baseUrl() + "/token");
        registry.add("panel.google-oauth.revoke-url", () -> GOOGLE.baseUrl() + "/revoke");
    }

    private static final String GMAIL = GoogleScopes.GMAIL_MODIFY;

    @Autowired
    GoogleUserTokens tokens;

    @Autowired
    GoogleGrants grants;

    @Autowired
    ApplicationEvents events;

    @BeforeEach
    void reset() {
        GOOGLE.resetAll();
        GOOGLE.stubFor(post(urlPathEqualTo("/token")).willReturn(aResponse().withHeader("Content-Type", "application/json")
            .withBody("{\"access_token\":\"access-1\",\"expires_in\":3600,\"scope\":\"" + GMAIL + "\",\"token_type\":\"Bearer\"}")));
        GOOGLE.stubFor(post(urlPathEqualTo("/revoke")).willReturn(aResponse().withStatus(200)));
    }

    @AfterEach
    void cleanGrants() {
        jdbc.execute("DELETE FROM google_oauth_grants");
    }

    private TMember connected() {
        TMember member = newMember("Gosia", "Poczta", "mazowieckie");
        assertThat(grants.connect(member.getId(), "sub-" + member.getId(), member.getDomainEmail(), "refresh-secret",
            List.of(GMAIL))).isPresent();

        return member;
    }

    @Test
    void connectVerifiesTheTokenWithGoogleAndStoresItEncrypted() {
        TMember member = connected();

        assertThat(tokens.status(member.getId())).isEqualTo(GrantStatus.CONNECTED);
        assertThat(grants.view(member.getId()).scopes()).containsExactly(GMAIL);
        assertThat(jdbc.queryForObject(
            "SELECT position(convert_to('refresh-secret', 'UTF8') IN refresh_token_enc) FROM google_oauth_grants",
            Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT length(token_nonce) FROM google_oauth_grants", Integer.class)).isEqualTo(12);
        assertThat(auditCount("google-auth :: grant-connected")).isEqualTo(1);
        assertThat(events.stream(GoogleGrantConnected.class)).containsExactly(new GoogleGrantConnected(member.getId()));
        GOOGLE.verify(postRequestedFor(urlPathEqualTo("/token"))
            .withRequestBody(containing("grant_type=refresh_token"))
            .withRequestBody(containing("client_secret=test-client-secret")));
    }

    @Test
    void accessCachesTheAccessTokenAndReturnsTheAccountEmail() {
        TMember member = connected();
        GOOGLE.resetRequests();

        var first = tokens.access(member.getId(), Set.of(GMAIL));
        var second = tokens.access(member.getId(), Set.of(GMAIL));

        assertThat(first).isPresent();
        assertThat(first.get().accessToken()).isEqualTo("access-1");
        assertThat(first.get().email()).isEqualTo(member.getDomainEmail());
        assertThat(second).isPresent();
        assertThat(first.get().toString()).doesNotContain("access-1");
        GOOGLE.verify(0, postRequestedFor(urlPathEqualTo("/token")));
    }

    @Test
    void missingScopeYieldsNoAccess() {
        TMember member = connected();

        assertThat(tokens.access(member.getId(), Set.of(GoogleScopes.CHAT_MESSAGES))).isEmpty();
        assertThat(tokens.connectedMembers(GMAIL)).containsExactly(member.getId());
        assertThat(tokens.connectedMembers(GoogleScopes.CHAT_MESSAGES)).isEmpty();
    }

    @Test
    void invalidGrantMarksTheGrantAsNeedingReauthorization() {
        GOOGLE.stubFor(post(urlPathEqualTo("/token")).willReturn(aResponse().withHeader("Content-Type", "application/json")
            .withBody("{\"access_token\":\"short\",\"expires_in\":30,\"scope\":\"" + GMAIL + "\"}")));
        TMember member = connected();
        GOOGLE.stubFor(post(urlPathEqualTo("/token")).atPriority(1).willReturn(aResponse().withStatus(400)
            .withHeader("Content-Type", "application/json").withBody("{\"error\":\"invalid_grant\"}")));

        assertThat(tokens.access(member.getId(), Set.of(GMAIL))).isEmpty();
        assertThat(tokens.status(member.getId())).isEqualTo(GrantStatus.REAUTH_REQUIRED);
        assertThat(tokens.connectedMembers(GMAIL)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT refresh_token_enc IS NULL FROM google_oauth_grants", Boolean.class)).isTrue();
        assertThat(auditCount("google-auth :: grant-reauth-required")).isEqualTo(1);
    }

    @Test
    void rejectedRefreshTokenIsNotStored() {
        TMember member = newMember("Zofia", "Odmowa", "mazowieckie");
        GOOGLE.stubFor(post(urlPathEqualTo("/token")).atPriority(1).willReturn(aResponse().withStatus(400)
            .withHeader("Content-Type", "application/json").withBody("{\"error\":\"invalid_grant\"}")));

        assertThat(grants.connect(member.getId(), "sub", member.getDomainEmail(), "bad", List.of(GMAIL))).isEmpty();
        assertThat(tokens.status(member.getId())).isEqualTo(GrantStatus.MISSING);
    }

    @Test
    void revokeCallsGoogleAndWipesTheCiphertext() {
        TMember member = connected();

        grants.revoke(member.getId());

        assertThat(tokens.status(member.getId())).isEqualTo(GrantStatus.REVOKED);
        assertThat(tokens.access(member.getId(), Set.of(GMAIL))).isEmpty();
        assertThat(jdbc.queryForObject("SELECT refresh_token_enc IS NULL AND token_nonce IS NULL FROM google_oauth_grants",
            Boolean.class)).isTrue();
        assertThat(auditCount("google-auth :: grant-revoked")).isEqualTo(1);
        GOOGLE.verify(postRequestedFor(urlPathEqualTo("/revoke")).withRequestBody(equalTo("token=refresh-secret")));
    }

    @Test
    void membersWithoutAGrantAreMissing() {
        TMember member = newMember("Ola", "Brak", "mazowieckie");

        assertThat(tokens.status(member.getId())).isEqualTo(GrantStatus.MISSING);
        assertThat(grants.view(member.getId()).status()).isEqualTo(GrantStatus.MISSING);
        assertThat(tokens.access(member.getId(), Set.of(GMAIL))).isEmpty();
    }
}
