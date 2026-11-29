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
import org.mlodzirazem.panel.services.panelapi.directory.google.GoogleDirectoryException.Code;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.http.HttpStatus.NO_CONTENT;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoogleDirectoryClientTest {
    private static final String USER_JSON = """
        {"id":"110000000000000000001","primaryEmail":"Test.User@mlodzirazem.org","suspended":false,
         "aliases":["test.205.user@mlodzirazem.org"],
         "externalIds":[{"type":"custom","value":"keep-me"}]}""";

    @Test
    void disabledClientNeverContactsGoogle() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(false, false);

        assertThatThrownBy(() -> t.client.getUser("test.user@mlodzirazem.org"))
            .isInstanceOfSatisfying(GoogleDirectoryException.class, e -> assertThat(e.code()).isEqualTo(Code.DISABLED));
        assertThatThrownBy(t.client::listUsers).isInstanceOf(GoogleDirectoryException.class);
        t.server.verify();
    }

    @Test
    void writesNeedTheirOwnSwitch() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, false);

        assertThatThrownBy(() -> t.client.addAlias("test.user@mlodzirazem.org", "x.y@mlodzirazem.org"))
            .isInstanceOfSatisfying(GoogleDirectoryException.class, e -> assertThat(e.code()).isEqualTo(Code.WRITES_DISABLED));
        assertThatThrownBy(() -> t.client.addGroupMember("zo.mazowieckie@mlodzirazem.org", "a.b@mlodzirazem.org"))
            .isInstanceOf(GoogleDirectoryException.class);
        t.server.verify();
    }

    @Test
    void readsAUserAndNormalisesIt() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, false);
        t.expectTokenExchange();
        t.server.expect(requestTo(org.hamcrest.Matchers.startsWith(GoogleDirectoryTestSupport.API + "/admin/directory/v1/users/test.user%40mlodzirazem.org")))
                .andExpect(method(GET))
                .andExpect(header("Authorization", GoogleDirectoryTestSupport.BEARER))
                .andRespond(withSuccess(USER_JSON, APPLICATION_JSON));

        GoogleUser user = t.client.getUser(" Test.User@mlodzirazem.org ").orElseThrow();

        assertThat(user.id()).isEqualTo("110000000000000000001");
        assertThat(user.primaryEmail()).isEqualTo("test.user@mlodzirazem.org");
        assertThat(user.memberNumber()).isNull();
        assertThat(user.aliases()).containsExactly("test.205.user@mlodzirazem.org");
        assertThat(user.otherExternalIds()).containsExactly(new GoogleUser.ExternalId("custom", "keep-me"));
        assertThat(user.toString()).doesNotContain("mlodzirazem");
        t.server.verify();
    }

    @Test
    void anUnknownUserIsEmptyNotAnError() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, false);
        t.expectTokenExchange();
        t.server.expect(requestTo(org.hamcrest.Matchers.startsWith(GoogleDirectoryTestSupport.API + "/admin/directory/v1/users/")))
                .andRespond(withStatus(NOT_FOUND).contentType(APPLICATION_JSON).body("{\"error\":{\"message\":\"Resource Not Found: quoted-address\"}}"));

        assertThat(t.client.getUser("nobody@mlodzirazem.org")).isEmpty();
    }

    @Test
    void keysOutsideTheDomainNeverEnterAUrl() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);

        for (String key : List.of("someone@evil.example", "../etc", "a b@mlodzirazem.org", "", "@mlodzirazem.org")) {
            assertThatThrownBy(() -> t.client.getUser(key)).as(key)
                .isInstanceOfSatisfying(GoogleDirectoryException.class, e -> assertThat(e.code()).isEqualTo(Code.INVALID_KEY));
        }
        t.server.verify();
    }

    @Test
    void writesTheMemberNumberAndKeepsOtherExternalIds() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        t.server.expect(requestTo(org.hamcrest.Matchers.startsWith(GoogleDirectoryTestSupport.API + "/admin/directory/v1/users/")))
                .andExpect(method(GET))
                .andRespond(withSuccess(USER_JSON, APPLICATION_JSON));
        t.server.expect(requestTo(GoogleDirectoryTestSupport.API + "/admin/directory/v1/users/test.user%40mlodzirazem.org"))
                .andExpect(method(PATCH))
                .andExpect(jsonPath("$.externalIds[0].type").value("organization"))
                .andExpect(jsonPath("$.externalIds[0].value").value("000205"))
                .andExpect(jsonPath("$.externalIds[1].type").value("custom"))
                .andExpect(jsonPath("$.externalIds[1].value").value("keep-me"))
                .andRespond(withSuccess("{}", APPLICATION_JSON));

        assertThat(t.client.setMemberNumber("test.user@mlodzirazem.org", "000205")).isTrue();
        t.server.verify();
    }

    @Test
    void theSameNumberIsANoOpAndAnotherIsAConflict() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        String withNumber = USER_JSON.replace("\"externalIds\":[", "\"externalIds\":[{\"type\":\"organization\",\"value\":\"000205\"},");
        t.server.expect(requestTo(org.hamcrest.Matchers.startsWith(GoogleDirectoryTestSupport.API + "/admin/directory/v1/users/")))
                .andRespond(withSuccess(withNumber, APPLICATION_JSON));
        t.server.expect(requestTo(org.hamcrest.Matchers.startsWith(GoogleDirectoryTestSupport.API + "/admin/directory/v1/users/")))
                .andRespond(withSuccess(withNumber, APPLICATION_JSON));

        assertThat(t.client.setMemberNumber("test.user@mlodzirazem.org", "000205")).isFalse();
        assertThatThrownBy(() -> t.client.setMemberNumber("test.user@mlodzirazem.org", "000206"))
            .isInstanceOfSatisfying(GoogleDirectoryException.class, e -> assertThat(e.code()).isEqualTo(Code.MEMBER_NUMBER_CONFLICT));
        assertThatThrownBy(() -> t.client.setMemberNumber("test.user@mlodzirazem.org", "205"))
            .isInstanceOfSatisfying(GoogleDirectoryException.class, e -> assertThat(e.code()).isEqualTo(Code.REJECTED));
    }

    @Test
    void addsAnAlias() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        t.server.expect(requestTo(GoogleDirectoryTestSupport.API + "/admin/directory/v1/users/test.user%40mlodzirazem.org/aliases"))
                .andExpect(method(POST))
                .andExpect(jsonPath("$.alias").value("test.205.user@mlodzirazem.org"))
                .andRespond(withSuccess("{}", APPLICATION_JSON));

        t.client.addAlias("test.user@mlodzirazem.org", "Test.205.User@mlodzirazem.org");
        t.server.verify();
    }

    @Test
    void listsUsersAcrossPages() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, false);
        t.expectTokenExchange();
        t.server.expect(requestTo(org.hamcrest.Matchers.containsString("/admin/directory/v1/users?customer=my_customer&domain=mlodzirazem.org")))
                .andRespond(withSuccess("{\"users\":[{\"id\":\"1\",\"primaryEmail\":\"a.a@mlodzirazem.org\"}],\"nextPageToken\":\"p2\"}", APPLICATION_JSON));
        t.server.expect(requestTo(org.hamcrest.Matchers.containsString("pageToken=p2")))
                .andRespond(withSuccess("{\"users\":[{\"id\":\"2\",\"primaryEmail\":\"b.b@mlodzirazem.org\",\"suspended\":true}]}", APPLICATION_JSON));

        List<GoogleUser> users = t.client.listUsers();

        assertThat(users).extracting(GoogleUser::id).containsExactly("1", "2");
        assertThat(users.get(1).suspended()).isTrue();
        t.server.verify();
    }

    @Test
    void groupMembersAreListedAndChanged() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        t.server.expect(requestTo(org.hamcrest.Matchers.containsString("/groups/zo.mazowieckie%40mlodzirazem.org/members?")))
                .andRespond(withSuccess("{\"members\":[{\"id\":\"1\",\"email\":\"A.A@mlodzirazem.org\",\"role\":\"OWNER\",\"type\":\"USER\",\"status\":\"ACTIVE\"},"
                    + "{\"id\":\"2\",\"email\":\"b.b@mlodzirazem.org\",\"role\":\"MEMBER\",\"type\":\"USER\",\"status\":\"ACTIVE\"}]}", APPLICATION_JSON));
        t.server.expect(requestTo(GoogleDirectoryTestSupport.API + "/admin/directory/v1/groups/zo.mazowieckie%40mlodzirazem.org/members"))
                .andExpect(method(POST))
                .andExpect(jsonPath("$.role").value("MEMBER"))
                .andExpect(jsonPath("$.email").value("c.c@mlodzirazem.org"))
                .andRespond(withSuccess("{}", APPLICATION_JSON));
        t.server.expect(requestTo(GoogleDirectoryTestSupport.API + "/admin/directory/v1/groups/zo.mazowieckie%40mlodzirazem.org/members/b.b%40mlodzirazem.org"))
                .andExpect(method(DELETE))
                .andRespond(withStatus(NO_CONTENT));

        List<GoogleDirectoryClient.GroupMember> members = t.client.listGroupMembers("zo.mazowieckie@mlodzirazem.org");
        t.client.addGroupMember("zo.mazowieckie@mlodzirazem.org", "c.c@mlodzirazem.org");
        t.client.removeGroupMember("zo.mazowieckie@mlodzirazem.org", "b.b@mlodzirazem.org");

        assertThat(members).extracting(GoogleDirectoryClient.GroupMember::email).containsExactly("a.a@mlodzirazem.org", "b.b@mlodzirazem.org");
        assertThat(members).extracting(GoogleDirectoryClient.GroupMember::role).containsExactly("OWNER", "MEMBER");
        t.server.verify();
    }

    @Test
    void failuresCarryACodeNeverTheBodyOrCause() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, false);
        t.expectTokenExchange();
        t.server.expect(requestTo(org.hamcrest.Matchers.startsWith(GoogleDirectoryTestSupport.API)))
                .andRespond(withStatus(FORBIDDEN).contentType(APPLICATION_JSON).body("{\"error\":{\"message\":\"secret-address@mlodzirazem.org is not delegated\"}}"));

        assertThatThrownBy(() -> t.client.getUser("test.user@mlodzirazem.org"))
            .isInstanceOfSatisfying(GoogleDirectoryException.class, e -> {
                assertThat(e.code()).isEqualTo(Code.FORBIDDEN);
                assertThat(e.getMessage()).doesNotContain("secret-address");
                assertThat(e.getCause()).isNull();
            });
    }

    @Test
    void aRefusedTokenRequestIsATokenFailureWithoutCause() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, false);
        t.server.expect(requestTo(GoogleDirectoryTestSupport.TOKEN_URL))
                .andRespond(withStatus(org.springframework.http.HttpStatus.BAD_REQUEST).body("{\"error_description\":\"quoted assertion\"}"));

        assertThatThrownBy(() -> t.client.getUser("test.user@mlodzirazem.org"))
            .isInstanceOfSatisfying(GoogleDirectoryException.class, e -> {
                assertThat(e.code()).isEqualTo(Code.TOKEN_FAILED);
                assertThat(e.getCause()).isNull();
            });
    }

    @Test
    void anUnconfiguredAccountFailsBeforeAnyRequest() {
        GoogleDirectoryProperties empty = new GoogleDirectoryProperties(true, false, "mlodzirazem.org", "my_customer",
            "", "", "", GoogleDirectoryTestSupport.API, GoogleDirectoryTestSupport.TOKEN_URL, List.of());
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, false);
        GoogleAccessToken token = new GoogleAccessToken(empty, t.builder.build(), java.time.Clock.systemUTC());

        assertThatThrownBy(token::bearer)
            .isInstanceOfSatisfying(GoogleDirectoryException.class, e -> assertThat(e.code()).isEqualTo(Code.NOT_CONFIGURED));
        assertThat(empty.toString()).doesNotContain("PRIVATE");
    }
}
