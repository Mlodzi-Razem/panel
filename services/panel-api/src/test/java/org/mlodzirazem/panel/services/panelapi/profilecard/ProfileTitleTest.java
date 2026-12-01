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

package org.mlodzirazem.panel.services.panelapi.profilecard;

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.directory.sync.ProfileSyncProperties;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyScope;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembership;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyTemplate;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyTemplateMemberType;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ProfileTitleTest {
    private final ProfileCardService cards = new ProfileCardService(null, null, null, null,
        new ProfileSyncProperties(true, true, "memory", " · ", "Członek", 200, "okreg-", "0", "0 45 1 * * *"));

    private long ids;

    @Test
    void aMemberWithoutFunctionsGetsTheConfiguredTitle() {
        assertThat(cards.title(List.of())).isEqualTo("Członek");
    }

    @Test
    void aNationalBodyOutranksADistrictBodyEvenForALowerRole() {
        TBodyMembership district = seat("Okręg", BodyKind.DISTRICT_BOARD, BodyScope.LOCAL, "CHAIR", "Przewodniczący", 2020);
        TBodyMembership national = seat("Komisja Rewizyjna", BodyKind.AUDIT_COMMISSION, BodyScope.GLOBAL, "MEMBER",
            "Członek", 2024);

        assertThat(cards.title(List.of(district, national))).isEqualTo("Członek Komisja Rewizyjna");
    }

    @Test
    void theChairComesBeforeTheSecretaryWithinTheSameBody() {
        TBodyMembership secretary = seat("Zarząd", BodyKind.NATIONAL_BOARD, BodyScope.GLOBAL, "SECRETARY", "Sekretarz", 2020);
        TBodyMembership chair = seat("Zarząd", BodyKind.NATIONAL_BOARD, BodyScope.GLOBAL, "CHAIR", "Przewodniczący", 2024);

        assertThat(cards.title(List.of(secretary, chair))).isEqualTo("Przewodniczący Zarząd");
    }

    @Test
    void theEarlierMandateWinsATie() {
        TBodyMembership later = seat("Zarząd Okręgu", BodyKind.DISTRICT_BOARD, BodyScope.LOCAL, "MEMBER", "Członek", 2024);
        TBodyMembership earlier = seat("Rada Okręgu", BodyKind.DISTRICT_BOARD, BodyScope.LOCAL, "MEMBER", "Członek", 2020);

        assertThat(cards.title(List.of(later, earlier))).isEqualTo("Członek Rada Okręgu");
    }

    private TBodyMembership seat(String bodyName, BodyKind kind, BodyScope scope, String code, String typeName, int year) {
        TBodyTemplate template = new TBodyTemplate();
        template.setKind(kind);
        template.setScope(scope);

        TBody body = new TBody();
        body.setBodyTemplate(template);
        body.setName(bodyName);

        TBodyTemplateMemberType type = new TBodyTemplateMemberType();
        type.setCode(code);
        type.setName(typeName);

        TBodyMembership membership = new TBodyMembership();
        membership.setId(++ids);
        membership.setBody(body);
        membership.setMemberType(type);
        membership.setValidFrom(LocalDate.of(year, 1, 1));

        return membership;
    }
}
