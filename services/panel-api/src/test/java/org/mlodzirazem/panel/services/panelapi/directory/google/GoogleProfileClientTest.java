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

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoogleProfileClientTest {
    private static final String USER = GoogleDirectoryTestSupport.API + "/admin/directory/v1/users/test.user%40mlodzirazem.org";
    private static final String BUILDINGS = GoogleDirectoryTestSupport.API
        + "/admin/directory/v1/customer/my_customer/resources/buildings";
    private static final String USER_JSON = """
        {"id":"1","primaryEmail":"test.user@mlodzirazem.org","thumbnailPhotoUrl":"https://photo.example/p",
         "organizations":[{"type":"work","primary":true,"title":"Stary","department":"Stary okręg","costCenter":"keep"},
                          {"type":"school","name":"Liceum"}],
         "locations":[{"type":"desk","area":"desk","buildingId":"okreg-1","floorName":"0"}]}""";

    @Test
    void readsTheCardPartOfAUser() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, false);
        t.expectTokenExchange();
        t.server.expect(requestTo(org.hamcrest.Matchers.startsWith(USER))).andExpect(method(GET))
                .andRespond(withSuccess(USER_JSON, APPLICATION_JSON));

        GoogleProfile profile = t.client.getProfile("test.user@mlodzirazem.org").orElseThrow();

        assertThat(profile.title()).isEqualTo("Stary");
        assertThat(profile.department()).isEqualTo("Stary okręg");
        assertThat(profile.buildingId()).isEqualTo("okreg-1");
        assertThat(profile.thumbnailPhotoUrl()).isEqualTo("https://photo.example/p");
        assertThat(profile.toString()).doesNotContain("Stary");
    }

    @Test
    void patchesTheTitleKeepingEveryOtherKeyAndEntry() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        t.server.expect(requestTo(org.hamcrest.Matchers.startsWith(USER))).andExpect(method(GET))
                .andRespond(withSuccess(USER_JSON, APPLICATION_JSON));
        t.server.expect(requestTo(USER)).andExpect(method(PATCH))
                .andExpect(jsonPath("$.organizations[0].title").value("Członek"))
                .andExpect(jsonPath("$.organizations[0].department").value("Mazowieckie"))
                .andExpect(jsonPath("$.organizations[0].primary").value(true))
                .andExpect(jsonPath("$.organizations[0].costCenter").value("keep"))
                .andExpect(jsonPath("$.organizations[1].name").value("Liceum"))
                .andExpect(jsonPath("$.locations[0].buildingId").value("okreg-13"))
                .andExpect(jsonPath("$.locations[0].type").value("desk"))
                .andExpect(jsonPath("$.locations[0].floorName").value("0"))
                .andExpect(jsonPath("$.phones").doesNotExist())
                .andExpect(jsonPath("$.addresses").doesNotExist())
                .andRespond(withSuccess("{}", APPLICATION_JSON));

        assertThat(t.client.patchProfile("test.user@mlodzirazem.org", "Członek", "Mazowieckie", "okreg-13", "0")).isTrue();
        t.server.verify();
    }

    @Test
    void sendsNothingWhenGoogleAlreadyHoldsTheCard() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        t.server.expect(requestTo(org.hamcrest.Matchers.startsWith(USER))).andExpect(method(GET))
                .andRespond(withSuccess(USER_JSON, APPLICATION_JSON));

        assertThat(t.client.patchProfile("test.user@mlodzirazem.org", "Stary", "Stary okręg", "okreg-1", "0")).isFalse();
        t.server.verify();
    }

    @Test
    void createsAMissingBuildingOnceWithOneFloorAndNoAddress() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        t.server.expect(requestTo(BUILDINGS + "/okreg-13")).andExpect(method(GET))
                .andRespond(withStatus(NOT_FOUND).contentType(APPLICATION_JSON).body("{}"));
        t.server.expect(requestTo(BUILDINGS)).andExpect(method(POST))
                .andExpect(jsonPath("$.buildingId").value("okreg-13"))
                .andExpect(jsonPath("$.buildingName").value("Mazowieckie"))
                .andExpect(jsonPath("$.floorNames[0]").value("0"))
                .andExpect(jsonPath("$.address").doesNotExist())
                .andRespond(withSuccess("{}", APPLICATION_JSON));
        t.server.expect(requestTo(BUILDINGS + "/okreg-13")).andExpect(method(GET))
                .andRespond(withSuccess("{\"buildingId\":\"okreg-13\",\"buildingName\":\"Mazowieckie\"}", APPLICATION_JSON));

        assertThat(t.client.ensureBuilding("okreg-13", "Mazowieckie", "0", true)).isTrue();
        assertThat(t.client.ensureBuilding("okreg-13", "Mazowieckie", "0", true)).isFalse();
        t.server.verify();
    }

    @Test
    void renamesABuildingAndComparesOnlyInDryRun() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        t.server.expect(requestTo(BUILDINGS + "/okreg-13")).andExpect(method(GET))
                .andRespond(withSuccess("{\"buildingId\":\"okreg-13\",\"buildingName\":\"Stara\"}", APPLICATION_JSON));
        t.server.expect(requestTo(BUILDINGS + "/okreg-13")).andExpect(method(PATCH))
                .andExpect(jsonPath("$.buildingName").value("Mazowieckie"))
                .andRespond(withSuccess("{}", APPLICATION_JSON));
        t.server.expect(requestTo(BUILDINGS + "/okreg-13")).andExpect(method(GET))
                .andRespond(withSuccess("{\"buildingId\":\"okreg-13\",\"buildingName\":\"Stara\"}", APPLICATION_JSON));

        assertThat(t.client.ensureBuilding("okreg-13", "Mazowieckie", "0", true)).isTrue();
        assertThat(t.client.ensureBuilding("okreg-13", "Mazowieckie", "0", false)).isTrue();
        t.server.verify();
    }
}
