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

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembership;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;

class ProfileCardApiTest extends ApiTestSupport {
    @Test
    void myCardShowsFunctionsDistrictAndOfficeButNeitherPhoneNorPrivateAddress() {
        TMember member = linked(newMember("Karolina", "Karta", "mazowieckie"));
        jdbc.update("UPDATE members SET member_id = '000205', pronouns = 'ona/jej', phone_numbers = ARRAY['+48600100200'], "
            + "address_line = 'Warszawa, Prosta 1' WHERE id = ?", member.getId());
        TBodyMembership seat = grant(member, body("press-spokesperson"), "SPOKESPERSON");

        var res = get(member, "/members/me/card");

        assertThat(res.status()).isEqualTo(200);
        JsonNode card = res.body();
        assertThat(card.path("memberNumber").asString()).isEqualTo("000205");
        assertThat(card.path("displayName").asString()).contains("Karolina");
        assertThat(card.path("pronouns").asString()).isEqualTo("ona/jej");
        assertThat(card.path("district").path("name").asString()).isEqualTo(district("mazowieckie").getName());
        assertThat(card.path("office").path("buildingId").asString()).isEqualTo("okreg-" + district("mazowieckie").getId());
        assertThat(card.path("functions")).hasSize(1);
        assertThat(card.path("functions").get(0).path("bodyName").asString()).isEqualTo(seat.getBody().getName());
        assertThat(card.path("title").asString()).contains(seat.getMemberType().getName());
        assertThat(card.path("email").asString()).isEqualTo(member.getDomainEmail());
        assertThat(card.toString()).doesNotContain("+48600100200").doesNotContain("Prosta").doesNotContain("phone")
            .doesNotContain("address");
    }

    @Test
    void aMemberWithoutAFunctionIsJustAMember() {
        TMember member = linked(newMember("Lidia", "Zwykla", "slaskie"));

        JsonNode card = get(member, "/members/me/card").body();

        assertThat(card.path("functions")).isEmpty();
        assertThat(card.path("title").asString()).isEqualTo("Członek");
    }

    @Test
    void anotherMembersCardNeedsTheSameRightsAsTheirRecord() {
        TMember target = linked(newMember("Marta", "Cel", "pomorskie"));
        TMember stranger = linked(newMember("Nina", "Obca", "slaskie"));
        TMember secretary = linked(newMember("Sam", "Secretary", "pomorskie"));
        grant(secretary, body("national-board"), "SECRETARY");

        assertThat(get(stranger, "/members/" + target.getId() + "/card").status()).isEqualTo(403);
        assertThat(get(secretary, "/members/" + target.getId() + "/card").status()).isEqualTo(200);
        assertThat(get(target, "/members/" + target.getId() + "/card").status()).isEqualTo(200);
    }

    @Test
    void theManualSyncNeedsOrgansAdmin() {
        TMember member = linked(newMember("Olga", "Zwykla", "slaskie"));

        assertThat(post(member, "/members/" + member.getId() + "/profile-sync", null).status()).isEqualTo(403);
        assertThat(post(member, "/members/profile-sync", null).status()).isEqualTo(403);
    }
}
