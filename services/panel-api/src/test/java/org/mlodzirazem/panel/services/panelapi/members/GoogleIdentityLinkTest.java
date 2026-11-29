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

package org.mlodzirazem.panel.services.panelapi.members;

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.core.user.IdentityProvider;
import org.mlodzirazem.panel.services.panelapi.core.user.UserAuthInfo;
import org.mlodzirazem.panel.services.panelapi.directory.api.EntraUserLookup;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** The first Google Workspace sign-in in {@code google} identity mode (fork GW): only a verified e-mail links. */
@SpringBootTest(properties = {
    "panel.identity.provider=google",
    "panel.identity.google.client-id=panel-client.example"
})
@PostgresTest
class GoogleIdentityLinkTest extends DomainTestSupport {
    @Autowired
    CurrentMemberResolver resolver;

    @MockitoBean
    EntraUserLookup entraUsers;

    private static UserAuthInfo signIn(String sub, String reportedEmail, String verifiedEmail) {
        return new UserAuthInfo(sub, reportedEmail, null, IdentityProvider.GOOGLE, verifiedEmail);
    }

    private TMember numbered(String first, String last, String number) {
        TMember member = newMember(first, last, "mazowieckie");
        jdbc.update("UPDATE members SET member_id = ? WHERE id = ?", number, member.getId());
        return member;
    }

    @Test
    void theReportedEmailAloneNeverLinks() {
        TMember member = numbered("Ala", "Reported", "000401");

        assertThat(resolver.resolve(signIn("1100001", member.getDomainEmail(), null))).isEmpty();
        assertThat(identities(member)).isZero();
    }

    @Test
    void aVerifiedDomainEmailLinksOnceAndRecordsHow() {
        TMember member = numbered("Bea", "Verified", "000402");

        Optional<TMember> linked = resolver.resolve(signIn("1100002", null, member.getDomainEmail().toUpperCase()));

        assertThat(linked).map(TMember::getId).contains(member.getId());
        assertThat(jdbc.queryForMap("SELECT linked_via, hosted_domain, subject FROM member_identities WHERE member_id = ?", member.getId()))
            .containsEntry("linked_via", "DOMAIN_EMAIL")
            .containsEntry("hosted_domain", member.getDomainEmail().substring(member.getDomainEmail().indexOf('@') + 1))
            .containsEntry("subject", "1100002");
        assertThat(resolver.resolve(signIn("1100002", null, null))).map(TMember::getId).contains(member.getId());
    }

    @Test
    void anAliasLinksAndIsRecordedAsAlias() {
        TMember member = numbered("Cia", "Alias", "000403");
        String domain = member.getDomainEmail().substring(member.getDomainEmail().indexOf('@') + 1);
        String alias = "cia.000403.alias@" + domain;
        jdbc.update("UPDATE members SET domain_email_aliases = ARRAY[?]::text[] WHERE id = ?", alias, member.getId());

        assertThat(resolver.resolve(signIn("1100003", null, alias))).map(TMember::getId).contains(member.getId());
        assertThat(jdbc.queryForObject("SELECT linked_via FROM member_identities WHERE member_id = ?", String.class, member.getId()))
            .isEqualTo("ALIAS");
    }

    @Test
    void aNumberInTheAddressThatIsNotTheMembersBlocksTheLink() {
        TMember member = numbered("Dan", "Wrong", "000404");
        String domain = member.getDomainEmail().substring(member.getDomainEmail().indexOf('@') + 1);
        String alias = "dan.000999.wrong@" + domain;
        jdbc.update("UPDATE members SET domain_email_aliases = ARRAY[?]::text[] WHERE id = ?", alias, member.getId());

        assertThat(resolver.resolve(signIn("1100004", null, alias))).isEmpty();
        assertThat(identities(member)).isZero();
    }

    @Test
    void membersWithoutALinkableNumberNeverLink() {
        TMember trial = numbered("Eli", "Trial", "990001");
        TMember fixture = numbered("Fil", "Fixture", "950001");
        TMember unnumbered = newMember("Gus", "Nonumber", "mazowieckie");
        jdbc.update("UPDATE members SET member_id = NULL WHERE id = ?", unnumbered.getId());

        assertThat(resolver.resolve(signIn("1100005", null, trial.getDomainEmail()))).isEmpty();
        assertThat(resolver.resolve(signIn("1100006", null, fixture.getDomainEmail()))).isEmpty();
        assertThat(resolver.resolve(signIn("1100007", null, unnumbered.getDomainEmail()))).isEmpty();
    }

    @Test
    void aMemberKeepsItsFirstGoogleSub() {
        TMember member = numbered("Hal", "Twice", "000405");
        jdbc.update("INSERT INTO member_identities (member_id, provider, subject) VALUES (?, 'GOOGLE'::identity_provider, '1100008')",
            member.getId());

        assertThat(resolver.resolve(signIn("1100009", null, member.getDomainEmail()))).isEmpty();
    }

    private int identities(TMember member) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM member_identities WHERE member_id = ?", Integer.class, member.getId());
    }
}
