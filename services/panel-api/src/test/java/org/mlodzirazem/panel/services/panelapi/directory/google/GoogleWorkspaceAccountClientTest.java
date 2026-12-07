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

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoogleWorkspaceAccountClientTest {
    private static final String USERS = GoogleDirectoryTestSupport.API + "/admin/directory/v1/users";
    private static final String CREATED = """
        {"id":"110","primaryEmail":"jan.kowalski@mlodzirazem.org",
         "externalIds":[{"type":"organization","value":"000123"}]}""";

    @Test
    void createsAUserWithTheMemberNumberAndTheOrgUnit() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        t.server.expect(requestTo(USERS)).andExpect(method(POST))
            .andExpect(header("Authorization", GoogleDirectoryTestSupport.BEARER))
            .andExpect(jsonPath("$.primaryEmail").value("jan.kowalski@mlodzirazem.org"))
            .andExpect(jsonPath("$.name.givenName").value("Jan"))
            .andExpect(jsonPath("$.name.familyName").value("Kowalski"))
            .andExpect(jsonPath("$.password").value("Secret-password-1"))
            .andExpect(jsonPath("$.changePasswordAtNextLogin").value(false))
            .andExpect(jsonPath("$.orgUnitPath").value("/Czlonkowie"))
            .andExpect(jsonPath("$.externalIds[0].type").value("organization"))
            .andExpect(jsonPath("$.externalIds[0].value").value("000123"))
            .andRespond(withSuccess(CREATED, APPLICATION_JSON));

        GoogleUser user = t.client.createUser("Jan.Kowalski@mlodzirazem.org", "Jan", "Kowalski", "000123", "/Czlonkowie",
            "Secret-password-1");

        assertThat(user.id()).isEqualTo("110");
        assertThat(user.primaryEmail()).isEqualTo("jan.kowalski@mlodzirazem.org");
        assertThat(user.memberNumber()).isEqualTo("000123");
        assertThat(user.toString()).doesNotContain("kowalski");
        t.server.verify();
    }

    @Test
    void reportsADuplicateUserAsAlreadyExisting() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        t.server.expect(requestTo(USERS)).andExpect(method(POST))
            .andRespond(withStatus(CONFLICT).contentType(APPLICATION_JSON).body("{\"error\":{\"message\":\"Entity already exists.\"}}"));

        assertThatThrownBy(() -> t.client.createUser("jan.kowalski@mlodzirazem.org", "Jan", "Kowalski", "000123", "/", "Secret-password-1"))
            .isInstanceOfSatisfying(GoogleDirectoryException.class,
                e -> assertThat(e.code()).isEqualTo(GoogleDirectoryException.Code.ALREADY_EXISTS));
    }

    @Test
    void refusesToCreateWhenWritesAreOffOrTheInputIsMalformed() {
        GoogleDirectoryTestSupport readOnly = new GoogleDirectoryTestSupport(true, false);

        assertThatThrownBy(() -> readOnly.client.createUser("jan.kowalski@mlodzirazem.org", "Jan", "Kowalski", "000123", "/", "Secret-password-1"))
            .isInstanceOfSatisfying(GoogleDirectoryException.class,
                e -> assertThat(e.code()).isEqualTo(GoogleDirectoryException.Code.WRITES_DISABLED));

        GoogleDirectoryTestSupport writable = new GoogleDirectoryTestSupport(true, true);

        assertThatThrownBy(() -> writable.client.createUser("jan.kowalski@mlodzirazem.org", "Jan", "Kowalski", "12", "/", "Secret-password-1"))
            .isInstanceOfSatisfying(GoogleDirectoryException.class,
                e -> assertThat(e.code()).isEqualTo(GoogleDirectoryException.Code.REJECTED));
        assertThatThrownBy(() -> writable.client.createUser("jan.kowalski@mlodzirazem.org", "Jan", "Kowalski", "000123", "Czlonkowie", "Secret-password-1"))
            .isInstanceOfSatisfying(GoogleDirectoryException.class,
                e -> assertThat(e.code()).isEqualTo(GoogleDirectoryException.Code.REJECTED));
        assertThatThrownBy(() -> writable.client.createUser("jan.kowalski@other.example", "Jan", "Kowalski", "000123", "/", "Secret-password-1"))
            .isInstanceOfSatisfying(GoogleDirectoryException.class,
                e -> assertThat(e.code()).isEqualTo(GoogleDirectoryException.Code.INVALID_KEY));
    }

    @Test
    void setsThePasswordWithoutForcingAChange() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        t.server.expect(requestTo(USERS + "/jan.kowalski%40mlodzirazem.org")).andExpect(method(PATCH))
            .andExpect(jsonPath("$.password").value("Chosen-password-9"))
            .andExpect(jsonPath("$.changePasswordAtNextLogin").value(false))
            .andRespond(withSuccess("{}", APPLICATION_JSON));

        t.client.setPassword("jan.kowalski@mlodzirazem.org", "Chosen-password-9");

        t.server.verify();
    }
}
