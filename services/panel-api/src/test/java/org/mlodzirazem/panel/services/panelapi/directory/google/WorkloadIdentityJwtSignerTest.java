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
package org.mlodzirazem.panel.services.panelapi.directory.google;

import com.nimbusds.jose.util.JSONObjectUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Keyless signing: pod token -> STS -> signJwt -> the usual JWT bearer exchange. Google is never contacted. */
class WorkloadIdentityJwtSignerTest {
    private static final String STS = "https://sts.example/v1/token";
    private static final String IAM = "https://iam.example";
    private static final String ACCOUNT = "panel@project.example";
    private static final String SIGN_JWT = IAM + "/v1/projects/-/serviceAccounts/panel%40project.example:signJwt";
    private static final String AUDIENCE =
        "//iam.googleapis.com/projects/1/locations/global/workloadIdentityPools/panel/providers/stage";
    private static final String SCOPE = "https://www.googleapis.com/auth/gmail.send";

    @TempDir
    Path dir;

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC);

    private GoogleDelegatedTokens tokens(Path tokenFile, boolean enabled, String audience) {
        GoogleDirectoryProperties directory = new GoogleDirectoryProperties(false, false, "mlodzirazem.org", "my_customer",
            ACCOUNT, "", "", GoogleDirectoryTestSupport.API, GoogleDirectoryTestSupport.TOKEN_URL, List.of());
        GoogleWorkloadIdentityProperties federation =
            new GoogleWorkloadIdentityProperties(enabled, audience, tokenFile.toString(), STS, IAM);
        RestClient rest = builder.build();

        return new GoogleDelegatedTokens(directory, new WorkloadIdentityJwtSigner(federation, ACCOUNT, rest, clock), rest, clock);
    }

    private Path podToken() throws Exception {
        return Files.writeString(dir.resolve("token"), "pod-token\n");
    }

    private static String body(org.springframework.http.client.ClientHttpRequest request) throws java.io.IOException {
        return ((MockClientHttpRequest) request).getBodyAsString();
    }

    private static Map<String, Object> payload(org.springframework.http.client.ClientHttpRequest request)
        throws java.io.IOException {
        try {
            return JSONObjectUtils.parse((String) JSONObjectUtils.parse(body(request)).get("payload"));
        } catch (java.text.ParseException e) {
            throw new AssertionError("signJwt body is not JSON", e);
        }
    }

    @Test
    void exchangesThePodTokenAndLetsGoogleSignTheDelegatedAssertion() throws Exception {
        GoogleDelegatedTokens tokens = tokens(podToken(), true, AUDIENCE);

        server.expect(once(), requestTo(STS)).andExpect(method(POST))
              .andExpect(request -> {
                  String form = URLDecoder.decode(body(request), StandardCharsets.UTF_8);
                  assertThat(form).contains("audience=" + AUDIENCE, "subject_token=pod-token",
                      "grant_type=urn:ietf:params:oauth:grant-type:token-exchange",
                      "subject_token_type=urn:ietf:params:oauth:token-type:jwt");
              })
              .andRespond(withSuccess("{\"access_token\":\"federated\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(SIGN_JWT)).andExpect(method(POST))
              .andExpect(header("Authorization", "Bearer federated"))
              .andExpect(request -> {
                  Map<String, Object> payload = payload(request);
                  assertThat(payload.get("iss")).isEqualTo(ACCOUNT);
                  assertThat(payload.get("sub")).isEqualTo("a@mlodzirazem.org");
                  assertThat(payload.get("scope")).isEqualTo(SCOPE);
                  assertThat(payload.get("aud")).isEqualTo(GoogleDirectoryTestSupport.TOKEN_URL);
              })
              .andRespond(withSuccess("{\"keyId\":\"k\",\"signedJwt\":\"signed-a\"}", MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(GoogleDirectoryTestSupport.TOKEN_URL))
              .andExpect(request -> assertThat(body(request)).contains("assertion=signed-a"))
              .andRespond(withSuccess("{\"access_token\":\"mail-a\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
        // a second subject reuses the federated token: no second STS call
        server.expect(once(), requestTo(SIGN_JWT))
              .andRespond(withSuccess("{\"signedJwt\":\"signed-b\"}", MediaType.APPLICATION_JSON));
        server.expect(once(), requestTo(GoogleDirectoryTestSupport.TOKEN_URL))
              .andRespond(withSuccess("{\"access_token\":\"mail-b\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));

        assertThat(tokens.configured()).isTrue();
        assertThat(tokens.bearer("a@mlodzirazem.org", SCOPE)).isEqualTo("mail-a");
        assertThat(tokens.bearer("b@mlodzirazem.org", SCOPE)).isEqualTo("mail-b");
        server.verify();
    }

    @Test
    void aRefusalCarriesACodeOnly() throws Exception {
        GoogleDelegatedTokens tokens = tokens(podToken(), true, AUDIENCE);
        server.expect(requestTo(STS))
              .andRespond(withStatus(FORBIDDEN).body("{\"error\":\"invalid_grant\",\"error_description\":\"pod-token\"}"));

        assertThatThrownBy(() -> tokens.bearer("a@mlodzirazem.org", SCOPE))
            .isInstanceOf(IllegalStateException.class).hasMessage("FEDERATION_FAILED").hasNoCause();
    }

    @Test
    void aMissingPodTokenFailsBeforeAnyCall() {
        GoogleDelegatedTokens tokens = tokens(dir.resolve("absent"), true, AUDIENCE);

        assertThatThrownBy(() -> tokens.bearer("a@mlodzirazem.org", SCOPE))
            .isInstanceOf(IllegalStateException.class).hasMessage("FEDERATION_FAILED");
        server.verify();
    }

    @Test
    void isNotConfiguredWhenOffOrWithoutTheProvider() throws Exception {
        assertThat(tokens(podToken(), false, AUDIENCE).configured()).isFalse();
        assertThat(tokens(podToken(), true, " ").configured()).isFalse();
        assertThatThrownBy(() -> tokens(podToken(), true, "").bearer("a@mlodzirazem.org", SCOPE))
            .isInstanceOf(IllegalStateException.class).hasMessage("NOT_CONFIGURED");
    }
}
