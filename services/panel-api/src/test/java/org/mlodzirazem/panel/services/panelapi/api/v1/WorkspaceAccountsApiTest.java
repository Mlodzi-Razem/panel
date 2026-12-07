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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.accounts.WorkspaceAccountService;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceAccountPort;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceAccountPort.Mode;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceAccountPort.NewAccount;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceAccountPort.RemoteAccount;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailDispatch;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailMessage;
import org.mlodzirazem.panel.services.panelapi.mail.api.TransactionalMail;
import org.mlodzirazem.panel.services.panelapi.members.MemberField;
import org.mlodzirazem.panel.services.panelapi.members.NewMember;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkspaceAccountsApiTest extends ApiTestSupport {
    private static final Pattern LINK = Pattern.compile("/aktywacja/([A-Za-z0-9_-]+)");

    @Autowired
    WorkspaceAccountService accounts;

    @MockitoBean
    WorkspaceAccountPort directory;

    @MockitoBean
    TransactionalMail mail;

    TMember zo;
    TMember outsider;
    TMember plain;

    @DynamicPropertySource
    static void provisioning(DynamicPropertyRegistry registry) {
        registry.add("panel.google.provisioning.enabled", () -> "true");
        registry.add("panel.google.provisioning.dry-run", () -> "false");
    }

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE workspace_account_events, workspace_activation_tokens, workspace_accounts");
        when(directory.mode()).thenReturn(Mode.LIVE);
        when(directory.domain()).thenReturn("mlodzirazem.org");
        when(directory.addressTaken(anyString())).thenReturn(false);
        when(directory.find(anyString())).thenReturn(Optional.empty());
        doAnswer(call -> {
            NewAccount account = call.getArgument(0);
            return new RemoteAccount("4242", account.address(), account.memberNumber());
        }).when(directory).create(any());
        when(mail.sendAfterCommit(any())).thenReturn(MailDispatch.SCHEDULED);

        zo = linked(newMember("Ola", "Okregowa", "mazowieckie"));
        grant(zo, board("mazowieckie"), "COORDINATOR");
        outsider = linked(newMember("Oskar", "Slaski", "slaskie"));
        grant(outsider, board("slaskie"), "COORDINATOR");
        plain = linked(newMember("Pan", "Plain", "mazowieckie"));
    }

    private TMember admitted() {
        Map<MemberField, Object> values = new EnumMap<>(MemberField.class);
        values.put(MemberField.PREFERRED_NAME_FIRST, "Jan");
        values.put(MemberField.PREFERRED_NAME_LAST, "Kowalski");
        values.put(MemberField.FORMAL_NAME_FIRST, "Jan");
        values.put(MemberField.FORMAL_NAME_LAST, "Kowalski");
        values.put(MemberField.BIRTH_DATE, LocalDate.of(2003, 3, 3));
        values.put(MemberField.MEMBER_ID, "000321");
        values.put(MemberField.PRIVATE_EMAILS, List.of("jan.prywatny@kandydat.example"));

        TMember member = memberService.create(new NewMember(values, district("mazowieckie").getId(), false));
        accounts.provisionAfterAdmission(member.getId());
        return member;
    }

    private String token() {
        ArgumentCaptor<MailMessage> captor = ArgumentCaptor.forClass(MailMessage.class);
        verify(mail, org.mockito.Mockito.atLeastOnce()).sendAfterCommit(captor.capture());
        Matcher matcher = LINK.matcher(captor.getValue().textBody());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private Res anonymous(HttpMethod method, String path, Object body) {
        return call(method, path, null, body);
    }

    @Test
    void anUnknownLinkIsTheSameAnonymousNotFoundForEveryFailure() {
        Res unknown = anonymous(HttpMethod.GET, "/public/account-activation/nieznany-token-nieznany-token", null);
        Res malformed = anonymous(HttpMethod.GET, "/public/account-activation/krotki", null);
        Res post = anonymous(HttpMethod.POST, "/public/account-activation/nieznany-token-nieznany-token",
            Map.of("password", "Chosen-password-9"));

        assertThat(unknown.status()).isEqualTo(404);
        assertThat(unknown.code()).isEqualTo("TOKEN_INVALID");
        assertThat(malformed.status()).isEqualTo(404);
        assertThat(malformed.code()).isEqualTo("TOKEN_INVALID");
        assertThat(post.status()).isEqualTo(404);
        assertThat(post.code()).isEqualTo("TOKEN_INVALID");
    }

    @Test
    void theInvitedMemberActivatesTheAccountOnceWithoutSigningIn() {
        admitted();
        String token = token();
        String path = "/public/account-activation/" + token;

        Res offer = anonymous(HttpMethod.GET, path, null);
        assertThat(offer.status()).isEqualTo(200);
        assertThat(offer.body().path("address").asString()).isEqualTo("jan.kowalski@mlodzirazem.org");

        Res tooShort = anonymous(HttpMethod.POST, path, Map.of("password", "krotkie"));
        assertThat(tooShort.status()).isEqualTo(422);
        assertThat(tooShort.code()).isEqualTo("PASSWORD_TOO_SHORT");

        Res missing = anonymous(HttpMethod.POST, path, Map.of());
        assertThat(missing.status()).isEqualTo(422);

        Res done = anonymous(HttpMethod.POST, path, Map.of("password", "Chosen-password-9"));
        assertThat(done.status()).isEqualTo(200);
        assertThat(done.body().path("address").asString()).isEqualTo("jan.kowalski@mlodzirazem.org");
        verify(directory).setPassword("jan.kowalski@mlodzirazem.org", "Chosen-password-9");

        Res again = anonymous(HttpMethod.GET, path, null);
        assertThat(again.status()).isEqualTo(404);
        assertThat(again.code()).isEqualTo("TOKEN_INVALID");
        assertThat(anonymous(HttpMethod.POST, path, Map.of("password", "Another-password-9")).status()).isEqualTo(404);
    }

    @Test
    void aManagerOfTheDistrictSeesTheStateAndResendsTheLink() {
        TMember member = admitted();
        String path = "/members/" + member.getId() + "/workspace-account";

        Res view = get(zo, path);
        assertThat(view.status()).isEqualTo(200);
        assertThat(view.body().path("state").asString()).isEqualTo("CREATED");
        assertThat(view.body().path("address").asString()).isEqualTo("jan.kowalski@mlodzirazem.org");
        assertThat(view.body().path("invitationExpiresAt").isMissingNode()
            || view.body().path("invitationExpiresAt").isNull()).isFalse();

        String oldToken = token();
        Res resent = post(zo, path + "/invitation", Map.of());
        assertThat(resent.status()).isEqualTo(201);
        assertThat(resent.body().path("dispatch").asString()).isEqualTo("SCHEDULED");
        assertThat(token()).isNotEqualTo(oldToken);
        assertThat(anonymous(HttpMethod.GET, "/public/account-activation/" + oldToken, null).status()).isEqualTo(404);
    }

    @Test
    void othersAreRefusedAndAMemberWithoutAnAccountIsNotFound() {
        TMember member = admitted();
        String path = "/members/" + member.getId() + "/workspace-account";

        assertThat(get(outsider, path).status()).isEqualTo(403);
        assertThat(get(plain, path).status()).isEqualTo(403);
        assertThat(post(plain, path + "/invitation", Map.of()).status()).isEqualTo(403);
        assertThat(post(outsider, path + "/invitation", Map.of()).status()).isEqualTo(403);
        assertThat(call(HttpMethod.GET, path, null, null).status()).isEqualTo(401);

        Res none = get(zo, "/members/" + plain.getId() + "/workspace-account");
        assertThat(none.status()).isEqualTo(404);
        assertThat(none.code()).isEqualTo("ACCOUNT_NOT_FOUND");
    }
}
