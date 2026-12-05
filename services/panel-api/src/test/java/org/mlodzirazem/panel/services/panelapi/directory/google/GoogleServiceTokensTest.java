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

import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoogleServiceTokensTest {
    private static final String SCOPE = "https://www.googleapis.com/auth/chat.bot";

    private final GoogleDirectoryTestSupport support = new GoogleDirectoryTestSupport(false, false);
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-29T12:00:00Z"), ZoneOffset.UTC);
    private final GoogleServiceTokens tokens = new GoogleServiceTokens(support.properties,
        new PrivateKeyJwtSigner(support.properties.privateKey()), builder.build(), clock);

    @Test
    void signsAnAssertionWithoutASubjectAndCachesTheToken() throws Exception {
        AtomicReference<String> form = new AtomicReference<>();
        server.expect(requestTo(GoogleDirectoryTestSupport.TOKEN_URL))
              .andExpect(method(POST))
              .andExpect(request -> form.set(((org.springframework.mock.http.client.MockClientHttpRequest) request).getBodyAsString()))
              .andRespond(withSuccess("{\"access_token\":\"app-token\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));

        assertThat(tokens.configured()).isTrue();
        assertThat(tokens.bearer(SCOPE)).isEqualTo("app-token");
        assertThat(tokens.bearer(SCOPE)).isEqualTo("app-token");

        String assertion = java.net.URLDecoder.decode(form.get().replaceAll(".*assertion=", ""), "UTF-8");
        var claims = SignedJWT.parse(assertion).getJWTClaimsSet();
        assertThat(claims.getClaims()).doesNotContainKey("sub");
        assertThat(claims.getStringClaim("scope")).isEqualTo(SCOPE);
        assertThat(claims.getIssuer()).isEqualTo("panel@project.example");
        server.verify();
    }

    @Test
    void aRejectedExchangeFailsWithoutLeakingDetails() {
        server.expect(requestTo(GoogleDirectoryTestSupport.TOKEN_URL)).andRespond(withStatus(UNAUTHORIZED));

        assertThatThrownBy(() -> tokens.bearer(SCOPE)).isInstanceOf(IllegalStateException.class)
            .hasMessage("TOKEN_FAILED");
    }
}
