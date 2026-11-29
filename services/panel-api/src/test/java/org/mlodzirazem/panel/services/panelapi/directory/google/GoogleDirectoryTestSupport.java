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

package org.mlodzirazem.panel.services.panelapi.directory.google;

import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;

import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Fake service account and a stubbed HTTP layer: no test ever reaches Google. */
final class GoogleDirectoryTestSupport {
    static final String API = "https://admin.example";
    static final String TOKEN_URL = "https://token.example/token";
    static final String BEARER = "Bearer test-access-token";

    final RestClient.Builder builder = RestClient.builder();
    final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    final GoogleDirectoryProperties properties;
    final GoogleDirectoryClient client;

    GoogleDirectoryTestSupport(boolean enabled, boolean writeEnabled) {
        properties = new GoogleDirectoryProperties(enabled, writeEnabled, "mlodzirazem.org", "my_customer",
            "panel@project.example", generatedPem(), "admin@mlodzirazem.org", API, TOKEN_URL,
            List.of("https://www.googleapis.com/auth/admin.directory.user"));
        RestClient restClient = builder.build();
        Clock clock = Clock.fixed(Instant.parse("2026-11-29T12:00:00Z"), ZoneOffset.UTC);
        client = new GoogleDirectoryClient(properties, new GoogleAccessToken(properties, restClient, clock), restClient);
    }

    /** Expects the one token exchange (the token is cached afterwards). */
    void expectTokenExchange() {
        server.expect(requestTo(TOKEN_URL))
              .andExpect(method(POST))
              .andExpect(content().string(org.hamcrest.Matchers.containsString("grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer")))
              .andExpect(content().string(org.hamcrest.Matchers.containsString("assertion=")))
              .andRespond(withSuccess("{\"access_token\":\"test-access-token\",\"expires_in\":3600}", APPLICATION_JSON));
    }

    private static String generatedPem() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            String body = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(generator.generateKeyPair().getPrivate().getEncoded());
            return "-----BEGIN PRIVATE KEY-----\n" + body + "\n-----END PRIVATE KEY-----\n";
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
