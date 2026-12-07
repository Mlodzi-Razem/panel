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

package org.mlodzirazem.panel.services.panelapi.accounts.impl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.accounts.WorkspaceAccountException;
import org.mlodzirazem.panel.services.panelapi.accounts.WorkspaceAccountService;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceAccountPort;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceAccountPort.AccountFailure;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceAccountPort.Mode;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceAccountPort.NewAccount;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceAccountPort.RemoteAccount;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailDispatch;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailMessage;
import org.mlodzirazem.panel.services.panelapi.mail.api.TransactionalMail;
import org.mlodzirazem.panel.services.panelapi.members.MemberAdmitted;
import org.mlodzirazem.panel.services.panelapi.members.MemberField;
import org.mlodzirazem.panel.services.panelapi.members.NewMember;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.mockito.ArgumentCaptor;
import org.mockito.stubbing.Answer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {"panel.google.provisioning.enabled=true", "panel.google.provisioning.dry-run=false"})
@PostgresTest
class DefaultWorkspaceAccountServiceTest extends DomainTestSupport {
    private static final String DOMAIN = "mlodzirazem.org";
    private static final Pattern LINK = Pattern.compile("/aktywacja/([A-Za-z0-9_-]+)");

    @Autowired
    WorkspaceAccountService service;

    @Autowired
    WorkspaceAccountListener listener;

    @MockitoBean
    WorkspaceAccountPort port;

    @MockitoBean
    TransactionalMail mail;

    private int numbers = 100;

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE workspace_account_events, workspace_activation_tokens, workspace_accounts");
        when(port.mode()).thenReturn(Mode.LIVE);
        when(port.domain()).thenReturn(DOMAIN);
        when(port.addressTaken(anyString())).thenReturn(false);
        when(port.find(anyString())).thenReturn(Optional.empty());
        doAnswer(created()).when(port).create(any());
        when(mail.sendAfterCommit(any())).thenReturn(MailDispatch.SCHEDULED);
    }

    private static Answer<RemoteAccount> created() {
        return call -> {
            NewAccount account = call.getArgument(0);
            return new RemoteAccount("4242", account.address(), account.memberNumber());
        };
    }

    private TMember admitted(String first, String last) {
        Map<MemberField, Object> values = new EnumMap<>(MemberField.class);
        values.put(MemberField.PREFERRED_NAME_FIRST, first);
        values.put(MemberField.PREFERRED_NAME_LAST, last);
        values.put(MemberField.FORMAL_NAME_FIRST, first);
        values.put(MemberField.FORMAL_NAME_LAST, last);
        values.put(MemberField.BIRTH_DATE, LocalDate.of(2003, 3, 3));
        values.put(MemberField.MEMBER_ID, "%06d".formatted(numbers));
        values.put(MemberField.PRIVATE_EMAILS, List.of("prywatny" + numbers + "@kandydat.example"));
        numbers++;

        return memberService.create(new NewMember(values, district("mazowieckie").getId(), false));
    }

    private String state(long memberId) {
        return jdbc.queryForObject("SELECT state FROM workspace_accounts WHERE member_id = ?", String.class, memberId);
    }

    private String column(long memberId, String column) {
        return jdbc.queryForObject("SELECT " + column + " FROM workspace_accounts WHERE member_id = ?", String.class, memberId);
    }

    private List<String> events(long memberId) {
        return jdbc.queryForList("SELECT e.kind FROM workspace_account_events e JOIN workspace_accounts a ON a.id = e.account_id "
            + "WHERE a.member_id = ? ORDER BY e.id", String.class, memberId);
    }

    private void makeDue(long memberId) {
        jdbc.update("UPDATE workspace_accounts SET next_attempt_at = now() - interval '1 minute' WHERE member_id = ?", memberId);
    }

    private String lastToken() {
        ArgumentCaptor<MailMessage> captor = ArgumentCaptor.forClass(MailMessage.class);
        verify(mail, org.mockito.Mockito.atLeastOnce()).sendAfterCommit(captor.capture());
        Matcher matcher = LINK.matcher(captor.getValue().textBody());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    @Test
    void createsTheAccountFromThePreferredNameAndSendsTheInvitationToThePrivateAddress() {
        TMember member = admitted("Łukasz", "Żółć-Nowak");

        service.provisionAfterAdmission(member.getId());

        assertThat(state(member.getId())).isEqualTo("CREATED");
        assertThat(column(member.getId(), "address")).isEqualTo("lukasz.zolc-nowak@mlodzirazem.org");
        assertThat(column(member.getId(), "google_user_id")).isEqualTo("4242");
        assertThat(memberService.get(member.getId()).getDomainEmail()).isEqualTo("lukasz.zolc-nowak@mlodzirazem.org");

        ArgumentCaptor<NewAccount> account = ArgumentCaptor.forClass(NewAccount.class);
        verify(port).create(account.capture());
        assertThat(account.getValue().givenName()).isEqualTo("Łukasz");
        assertThat(account.getValue().familyName()).isEqualTo("Żółć-Nowak");
        assertThat(account.getValue().orgUnitPath()).isEqualTo("/");
        assertThat(account.getValue().password()).hasSizeGreaterThanOrEqualTo(24);

        ArgumentCaptor<MailMessage> message = ArgumentCaptor.forClass(MailMessage.class);
        verify(mail).sendAfterCommit(message.capture());
        String privateEmail = memberService.get(member.getId()).getPrivateEmails().getFirst();
        assertThat(message.getValue().recipient()).isEqualTo(privateEmail);
        assertThat(message.getValue().purpose()).isEqualTo("workspace-activation");
        assertThat(message.getValue().textBody()).contains("/aktywacja/", "lukasz.zolc-nowak@mlodzirazem.org")
            .doesNotContain(account.getValue().password());

        assertThat(events(member.getId())).containsExactly("ACCOUNT_CREATED", "LINK_SENT");
        assertThat(auditPayloads("accounts :: created")).doesNotContain("Łukasz", "Żółć", privateEmail);
    }

    @Test
    void storesOnlyTheHashOfTheToken() {
        TMember member = admitted("Jan", "Kowalski");

        service.provisionAfterAdmission(member.getId());

        String token = lastToken();
        String stored = jdbc.queryForObject("SELECT token_hash FROM workspace_activation_tokens", String.class);

        assertThat(stored).isEqualTo(DefaultWorkspaceAccountService.sha256Hex(token)).isNotEqualTo(token);
    }

    @Test
    void aSecondDeliveryOfTheEventCreatesNothingMore() {
        TMember member = admitted("Jan", "Kowalski");

        service.provisionAfterAdmission(member.getId());
        service.provisionAfterAdmission(member.getId());
        listener.onAdmitted(new MemberAdmitted(member.getId()));

        verify(port, times(1)).create(any());
        verify(mail, times(1)).sendAfterCommit(any());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workspace_accounts", Integer.class)).isEqualTo(1);
    }

    @Test
    void takesTheFirstFreeAddressWhenTheNameCollides() {
        Set<String> taken = Set.of("jan.kowalski@mlodzirazem.org", "jan.1.kowalski@mlodzirazem.org",
            "jan.2.kowalski@mlodzirazem.org");
        when(port.addressTaken(anyString())).thenAnswer(call -> taken.contains(call.<String>getArgument(0)));
        TMember member = admitted("Jan", "Kowalski");

        service.provisionAfterAdmission(member.getId());

        assertThat(column(member.getId(), "address")).isEqualTo("jan.3.kowalski@mlodzirazem.org");
    }

    @Test
    void skipsAnAddressAlreadyReservedForAnotherMember() {
        TMember first = admitted("Jan", "Kowalski");
        TMember second = admitted("Jan", "Kowalski");

        service.provisionAfterAdmission(first.getId());
        service.provisionAfterAdmission(second.getId());

        assertThat(column(first.getId(), "address")).isEqualTo("jan.kowalski@mlodzirazem.org");
        assertThat(column(second.getId(), "address")).isEqualTo("jan.1.kowalski@mlodzirazem.org");
    }

    @Test
    void doesNothingWhileTheFlagIsOffOrTheDirectoryIsOnlyDryRunning() {
        TMember member = admitted("Jan", "Kowalski");
        when(port.mode()).thenReturn(Mode.DRY_RUN);

        service.provisionAfterAdmission(member.getId());

        when(port.mode()).thenReturn(Mode.DISABLED);
        service.provisionAfterAdmission(member.getId());

        verify(port, never()).create(any());
        verify(mail, never()).sendAfterCommit(any());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM workspace_accounts", Integer.class)).isZero();
    }

    @Test
    void retriesAFailedCreationAndGivesUpAfterTheLastAttempt() {
        TMember member = admitted("Jan", "Kowalski");
        doThrow(new AccountFailure("UNAVAILABLE")).when(port).create(any());

        service.provisionAfterAdmission(member.getId());

        assertThat(state(member.getId())).isEqualTo("PENDING");
        assertThat(column(member.getId(), "last_error_code")).isEqualTo("UNAVAILABLE");
        assertThat(service.retryDue()).isZero();

        doAnswer(created()).when(port).create(any());
        makeDue(member.getId());

        assertThat(service.retryDue()).isEqualTo(1);
        assertThat(state(member.getId())).isEqualTo("CREATED");
        assertThat(events(member.getId())).contains("ACCOUNT_CREATED").doesNotContain("CREATE_FAILED");

        TMember doomed = admitted("Ewa", "Nowak");
        doThrow(new AccountFailure("FORBIDDEN")).when(port).create(any());
        service.provisionAfterAdmission(doomed.getId());
        jdbc.update("UPDATE workspace_accounts SET attempts = 9 WHERE member_id = ?", doomed.getId());
        makeDue(doomed.getId());

        service.retryDue();

        assertThat(state(doomed.getId())).isEqualTo("FAILED");
        assertThat(column(doomed.getId(), "last_error_code")).isEqualTo("FORBIDDEN");
        assertThat(events(doomed.getId())).containsExactly("CREATE_FAILED");
        assertThat(service.retryDue()).isZero();
    }

    @Test
    void adoptsAnAccountCreatedByAnEarlierAttemptThatWasNotRecorded() {
        TMember member = admitted("Jan", "Kowalski");
        doThrow(new AccountFailure("UNAVAILABLE")).when(port).create(any());
        service.provisionAfterAdmission(member.getId());
        String address = column(member.getId(), "address");

        when(port.find(address)).thenReturn(Optional.of(new RemoteAccount("77", address, memberService.get(member.getId()).getMemberId())));
        makeDue(member.getId());
        service.retryDue();

        assertThat(state(member.getId())).isEqualTo("CREATED");
        assertThat(column(member.getId(), "google_user_id")).isEqualTo("77");
        assertThat(events(member.getId())).contains("ACCOUNT_ADOPTED");
        verify(port, times(1)).create(any());
    }

    @Test
    void failsAtOnceWhenTheMemberAlreadyHasADomainAddress() {
        TMember member = newMember("Jan", "Kowalski", "mazowieckie");
        jdbc.update("UPDATE members SET member_id = '000555' WHERE id = ?", member.getId());

        service.provisionAfterAdmission(member.getId());

        assertThat(state(member.getId())).isEqualTo("FAILED");
        assertThat(column(member.getId(), "last_error_code")).isEqualTo("HAS_DOMAIN_EMAIL");
        verify(port, never()).create(any());
    }

    @Test
    void activatesWithTheLinkOnceAndThenTheLinkIsDead() {
        TMember member = admitted("Jan", "Kowalski");
        service.provisionAfterAdmission(member.getId());
        String token = lastToken();

        assertThat(service.offer(token)).hasValueSatisfying(o -> assertThat(o.address()).isEqualTo("jan.kowalski@mlodzirazem.org"));

        WorkspaceAccountService.ActivationOffer done = service.activate(token, "Chosen-password-9");

        assertThat(done.address()).isEqualTo("jan.kowalski@mlodzirazem.org");
        verify(port).setPassword("jan.kowalski@mlodzirazem.org", "Chosen-password-9");
        assertThat(state(member.getId())).isEqualTo("ACTIVATED");
        assertThat(events(member.getId())).containsExactly("ACCOUNT_CREATED", "LINK_SENT", "ACTIVATED");
        assertThat(service.offer(token)).isEmpty();
        assertThatThrownBy(() -> service.activate(token, "Another-password-9"))
            .isInstanceOfSatisfying(WorkspaceAccountException.class, e -> assertThat(e.getCode()).isEqualTo("TOKEN_INVALID"));
        verify(port, times(1)).setPassword(anyString(), anyString());
        assertThat(auditPayloads("accounts :: activated")).doesNotContain("Chosen-password-9");
    }

    @Test
    void aTooShortOrUnacceptablePasswordDoesNotBurnTheLink() {
        TMember member = admitted("Jan", "Kowalski");
        service.provisionAfterAdmission(member.getId());
        String token = lastToken();

        assertThatThrownBy(() -> service.activate(token, "krotkie"))
            .isInstanceOfSatisfying(WorkspaceAccountException.class, e -> assertThat(e.getCode()).isEqualTo("PASSWORD_TOO_SHORT"));
        assertThatThrownBy(() -> service.activate(token, "hasło-z-polskimi-znakami"))
            .isInstanceOfSatisfying(WorkspaceAccountException.class, e -> assertThat(e.getCode()).isEqualTo("PASSWORD_INVALID"));
        assertThatThrownBy(() -> service.activate(token, "x".repeat(101)))
            .isInstanceOfSatisfying(WorkspaceAccountException.class, e -> assertThat(e.getCode()).isEqualTo("PASSWORD_INVALID"));

        verify(port, never()).setPassword(anyString(), anyString());
        assertThat(service.offer(token)).isPresent();
        assertThat(service.activate(token, "Long-enough-password-1").address()).isEqualTo("jan.kowalski@mlodzirazem.org");
    }

    @Test
    void anExpiredOrUnknownLinkLooksTheSameAsAUsedOne() {
        TMember member = admitted("Jan", "Kowalski");
        service.provisionAfterAdmission(member.getId());
        String token = lastToken();
        jdbc.update("UPDATE workspace_activation_tokens SET expires_at = now() - interval '1 second'");

        assertThat(service.offer(token)).isEmpty();
        assertThat(service.offer("nieznany-token-nieznany-token")).isEmpty();
        assertThat(service.offer("za-krotki")).isEmpty();
        assertThatThrownBy(() -> service.activate(token, "Chosen-password-9"))
            .isInstanceOfSatisfying(WorkspaceAccountException.class, e -> assertThat(e.getCode()).isEqualTo("TOKEN_INVALID"));
        assertThatThrownBy(() -> service.activate("nieznany-token-nieznany-token", "Chosen-password-9"))
            .isInstanceOfSatisfying(WorkspaceAccountException.class, e -> assertThat(e.getCode()).isEqualTo("TOKEN_INVALID"));
        verify(port, never()).setPassword(anyString(), anyString());
    }

    @Test
    void aGoogleFailureOnActivationKeepsTheLinkUsable() {
        TMember member = admitted("Jan", "Kowalski");
        service.provisionAfterAdmission(member.getId());
        String token = lastToken();
        doThrow(new AccountFailure("UNAVAILABLE")).when(port).setPassword(anyString(), anyString());

        assertThatThrownBy(() -> service.activate(token, "Chosen-password-9"))
            .isInstanceOfSatisfying(WorkspaceAccountException.class, e -> assertThat(e.getCode()).isEqualTo("ACTIVATION_UNAVAILABLE"));

        assertThat(state(member.getId())).isEqualTo("CREATED");
        assertThat(service.offer(token)).isPresent();
    }

    @Test
    void aManagerSendsAFreshLinkThatReplacesTheOldOne() {
        TMember member = admitted("Jan", "Kowalski");
        TMember coordinator = newMember("Ada", "Zarzad", "mazowieckie");
        grant(coordinator, board("mazowieckie"), "COORDINATOR");
        service.provisionAfterAdmission(member.getId());
        String oldToken = lastToken();

        WorkspaceAccountService.Invitation invitation = service.resendInvitation(member.getId(), coordinator.getId());

        assertThat(invitation.dispatch()).isEqualTo("SCHEDULED");
        String newToken = lastToken();
        assertThat(newToken).isNotEqualTo(oldToken);
        assertThat(service.offer(oldToken)).isEmpty();
        assertThat(service.offer(newToken)).isPresent();
        assertThat(events(member.getId())).containsExactly("ACCOUNT_CREATED", "LINK_SENT", "LINK_REISSUED", "LINK_SENT");
        assertThat(service.find(member.getId(), coordinator.getId())).hasValueSatisfying(view -> {
            assertThat(view.state()).isEqualTo("CREATED");
            assertThat(view.invitationExpiresAt()).isAfter(Instant.now().plus(6, ChronoUnit.DAYS));
        });
    }

    @Test
    void onlyAManagerOfTheMembersDistrictMayResendOrInspect() {
        TMember member = admitted("Jan", "Kowalski");
        TMember outsider = newMember("Olek", "Obcy", "slaskie");
        grant(outsider, board("slaskie"), "COORDINATOR");
        service.provisionAfterAdmission(member.getId());

        assertThatThrownBy(() -> service.resendInvitation(member.getId(), outsider.getId()))
            .isInstanceOfSatisfying(WorkspaceAccountException.class, e -> assertThat(e.getCode()).isEqualTo("ACCOUNTS_MANAGE_REQUIRED"));
        assertThatThrownBy(() -> service.find(member.getId(), outsider.getId()))
            .isInstanceOfSatisfying(WorkspaceAccountException.class, e -> assertThat(e.getCode()).isEqualTo("ACCOUNTS_MANAGE_REQUIRED"));
    }

    @Test
    void anActivatedAccountGetsNoNewLink() {
        TMember member = admitted("Jan", "Kowalski");
        TMember coordinator = newMember("Ada", "Zarzad", "mazowieckie");
        grant(coordinator, board("mazowieckie"), "COORDINATOR");
        service.provisionAfterAdmission(member.getId());
        service.activate(lastToken(), "Chosen-password-9");

        assertThatThrownBy(() -> service.resendInvitation(member.getId(), coordinator.getId()))
            .isInstanceOfSatisfying(WorkspaceAccountException.class, e -> assertThat(e.getCode()).isEqualTo("INVITATION_NOT_APPLICABLE"));
        verify(mail, times(1)).sendAfterCommit(any());
    }

    @Test
    void recordsAMissingPrivateAddressAsAnUnsentLink() {
        TMember member = admitted("Jan", "Kowalski");
        jdbc.update("UPDATE members SET private_emails = '{}' WHERE id = ?", member.getId());

        service.provisionAfterAdmission(member.getId());

        assertThat(state(member.getId())).isEqualTo("CREATED");
        assertThat(events(member.getId())).containsExactly("ACCOUNT_CREATED", "LINK_NOT_SENT");
        verify(mail, never()).sendAfterCommit(any());
        verify(port, times(1)).create(any());
    }
}
