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

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.accounts.WorkspaceAccountException;
import org.mlodzirazem.panel.services.panelapi.accounts.WorkspaceAccountException.Kind;
import org.mlodzirazem.panel.services.panelapi.accounts.WorkspaceAccountService;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceAccountPort;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceAccountPort.AccountFailure;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceAccountPort.Mode;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceAccountPort.NewAccount;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceAccountPort.RemoteAccount;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceProvisioningProperties;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailDispatch;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailMessage;
import org.mlodzirazem.panel.services.panelapi.mail.api.TransactionalMail;
import org.mlodzirazem.panel.services.panelapi.members.MemberField;
import org.mlodzirazem.panel.services.panelapi.members.MemberService;
import org.mlodzirazem.panel.services.panelapi.members.PermissionService;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

@Slf4j
@Service
@EnableConfigurationProperties(WorkspaceProvisioningProperties.class)
class DefaultWorkspaceAccountService implements WorkspaceAccountService {
    static final int MIN_PASSWORD_LENGTH = 12;
    static final int MAX_PASSWORD_LENGTH = 100;
    static final int MAX_ADDRESS_INDEX = 99;
    static final int TOKEN_BYTES = 32;
    static final String MAIL_PURPOSE = "workspace-activation";

    private static final Pattern TOKEN_SHAPE = Pattern.compile("^[A-Za-z0-9_-]{20,128}$");
    private static final String PASSWORD_ALPHABET =
        "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%^&*-_=+";
    private static final Set<String> TERMINAL_CODES = Set.of("HAS_DOMAIN_EMAIL", "NAME_UNUSABLE", "NO_MEMBER_NUMBER",
        "NO_FREE_ADDRESS");
    private static final String SUBJECT = "Młodzi Razem — aktywacja Twojego konta";
    private static final ZoneId MAIL_ZONE = ZoneId.of("Europe/Warsaw");
    private static final DateTimeFormatter MAIL_EXPIRY_FORMAT =
        DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Locale.forLanguageTag("pl-PL"));

    private final WorkspaceAccountStore store;
    private final WorkspaceAccountPort port;
    private final WorkspaceProvisioningProperties properties;
    private final MemberService members;
    private final PermissionService permissions;
    private final TransactionalMail mail;
    private final AuditLog auditLog;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    DefaultWorkspaceAccountService(WorkspaceAccountStore store, WorkspaceAccountPort port,
                                   WorkspaceProvisioningProperties properties, MemberService members,
                                   PermissionService permissions,
                                   TransactionalMail mail, AuditLog auditLog,
                                   PlatformTransactionManager transactionManager, Clock clock) {
        this.store = store;
        this.port = port;
        this.properties = properties;
        this.members = members;
        this.permissions = permissions;
        this.mail = mail;
        this.auditLog = auditLog;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Override
    public void provisionAfterAdmission(long memberId) {
        if (!properties.enabled()) {
            return;
        }

        Mode mode = port.mode();

        if (mode == Mode.DISABLED) {
            log.info("workspace account for member {} not created: the Google directory is not available", memberId);
            return;
        }

        if (mode == Mode.DRY_RUN) {
            log.info("workspace account for member {} would be created (dry run)", memberId);
            return;
        }

        store.insertPending(memberId);
        store.byMember(memberId).ifPresent(account -> process(account.id()));
    }

    @Override
    public int retryDue() {
        if (!properties.enabled() || port.mode() != Mode.LIVE) {
            return 0;
        }

        int processed = 0;

        for (long id : store.due(clock.instant(), properties.maxAttempts(), 20)) {
            try {
                process(id);
                processed++;
            } catch (RuntimeException e) {
                log.warn("workspace account {} retry failed: {}", id, e.getClass().getSimpleName());
            }
        }

        return processed;
    }

    @Override
    public Optional<AccountView> find(long memberId, long actorMemberId) {
        requireManager(memberId, actorMemberId);
        Instant now = clock.instant();

        return store.byMember(memberId).map(a -> new AccountView(a.state(), a.address(), a.activatedAt(),
            store.openInvitationExpiry(a.id(), now).orElse(null), a.lastErrorCode()));
    }

    @Override
    public Invitation resendInvitation(long memberId, long actorMemberId) {
        requireManager(memberId, actorMemberId);

        WorkspaceAccountStore.Account account = store.byMember(memberId)
            .orElseThrow(() -> new WorkspaceAccountException(Kind.NOT_FOUND, "ACCOUNT_NOT_FOUND"));

        if (!STATE_CREATED.equals(account.state()) || account.address() == null) {
            throw new WorkspaceAccountException(Kind.CONFLICT, "INVITATION_NOT_APPLICABLE");
        }

        ensureDomainEmail(memberId, account.address());

        return issueInvitation(account, actorMemberId);
    }

    @Override
    public Optional<ActivationOffer> offer(String token) {
        return openAccount(token).map(a -> new ActivationOffer(a.address()));
    }

    @Override
    public ActivationOffer activate(String token, String password) {
        validatePassword(password);

        if (!TOKEN_SHAPE.matcher(token).matches()) {
            throw new WorkspaceAccountException(Kind.NOT_FOUND, "TOKEN_INVALID");
        }

        String hash = sha256Hex(token);
        Instant now = clock.instant();
        long accountId = store.claimToken(hash, now)
            .orElseThrow(() -> new WorkspaceAccountException(Kind.NOT_FOUND, "TOKEN_INVALID"));
        WorkspaceAccountStore.Account account = store.byId(accountId).orElse(null);

        if (account == null || account.address() == null || !STATE_CREATED.equals(account.state())) {
            throw new WorkspaceAccountException(Kind.NOT_FOUND, "TOKEN_INVALID");
        }

        try {
            port.setPassword(account.address(), password);
        } catch (AccountFailure e) {
            store.releaseToken(hash);
            log.warn("workspace account {} activation failed: {}", accountId, e.code());
            throw new WorkspaceAccountException(Kind.UNAVAILABLE, "ACTIVATION_UNAVAILABLE");
        }

        tx.executeWithoutResult(status -> {
            if (store.markActivated(accountId, clock.instant())) {
                store.event(accountId, "ACTIVATED", null, List.of("state"));
                auditLog.record("accounts :: activated", AuditPayload.of("accountId", accountId)
                    .withId("memberId", account.memberId()).withFields(List.of("state")));
            }
        });

        return new ActivationOffer(account.address());
    }

    void process(long accountId) {
        if (!store.claim(accountId, properties.maxAttempts(), clock.instant(), properties.retryDelay())) {
            return;
        }

        WorkspaceAccountStore.Account account = store.byId(accountId).orElseThrow();

        try {
            provision(account);
        } catch (AccountFailure e) {
            fail(account, e.code());
        } catch (RuntimeException e) {
            log.warn("workspace account {} creation failed: {}", accountId, e.getClass().getSimpleName());
            fail(account, "INTERNAL");
        }
    }

    private void provision(WorkspaceAccountStore.Account account) {
        TMember member = members.get(account.memberId());
        String number = member.getMemberId();

        if (number == null || !number.matches("\\d{6}")) {
            throw new AccountFailure("NO_MEMBER_NUMBER");
        }

        String address = account.address();

        if (address != null) {
            Optional<RemoteAccount> existing = port.find(address);

            if (existing.isPresent()) {
                if (number.equals(existing.get().memberNumber())) {
                    adopt(account, existing.get());
                    return;
                }

                store.setAddress(account.id(), null, clock.instant());
                address = null;
            }
        } else if (member.getDomainEmail() != null && !member.getDomainEmail().isBlank()) {
            throw new AccountFailure("HAS_DOMAIN_EMAIL");
        }

        if (address == null) {
            address = reserveAddress(account.id(), member);
        }

        String[] names = names(member);

        RemoteAccount created;

        try {
            created = port.create(new NewAccount(address, names[0], names[1], number, properties.orgUnitPath(),
                randomPassword()));
        } catch (AccountFailure e) {
            if ("ALREADY_EXISTS".equals(e.code())) {
                store.setAddress(account.id(), null, clock.instant());
            }
            throw e;
        }

        String createdAddress = address;
        tx.executeWithoutResult(status -> {
            store.markCreated(account.id(), created.id(), clock.instant());
            store.event(account.id(), "ACCOUNT_CREATED", null, List.of("address", "googleUserId"));
            auditLog.record("accounts :: created", AuditPayload.of("accountId", account.id())
                .withId("memberId", account.memberId()).withFields(List.of("address", "googleUserId")));
        });

        finish(account.id(), account.memberId(), createdAddress);
    }

    private void adopt(WorkspaceAccountStore.Account account, RemoteAccount remote) {
        tx.executeWithoutResult(status -> {
            store.markCreated(account.id(), remote.id(), clock.instant());
            store.event(account.id(), "ACCOUNT_ADOPTED", null, List.of("address", "googleUserId"));
            auditLog.record("accounts :: adopted", AuditPayload.of("accountId", account.id())
                .withId("memberId", account.memberId()).withFields(List.of("address", "googleUserId")));
        });

        finish(account.id(), account.memberId(), account.address());
    }

    private void finish(long accountId, long memberId, String address) {
        try {
            ensureDomainEmail(memberId, address);
        } catch (RuntimeException e) {
            log.warn("workspace account {} domain e-mail not set: {}", accountId, e.getClass().getSimpleName());
        }

        try {
            store.byId(accountId).ifPresent(account -> issueInvitation(account, null));
        } catch (RuntimeException e) {
            log.warn("workspace account {} invitation failed: {}", accountId, e.getClass().getSimpleName());
        }
    }

    private void ensureDomainEmail(long memberId, String address) {
        tx.executeWithoutResult(status -> {
            TMember member = members.get(memberId);
            String current = member.getDomainEmail();

            if (current == null || current.isBlank()) {
                members.update(memberId, Map.of(MemberField.DOMAIN_EMAIL, address));
            } else if (!current.equalsIgnoreCase(address)) {
                log.warn("member {} keeps a different domain e-mail than the created account", memberId);
            }
        });
    }

    private Invitation issueInvitation(WorkspaceAccountStore.Account account, @Nullable Long actorMemberId) {
        byte[] raw = new byte[TOKEN_BYTES];
        random.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        Instant now = clock.instant();
        Instant expiresAt = now.plus(Duration.ofDays(properties.linkTtlDays()));
        String address = account.address();

        tx.executeWithoutResult(status -> {
            store.revokeOpenTokens(account.id(), now);
            store.insertToken(account.id(), sha256Hex(token), expiresAt, now);

            if (actorMemberId != null) {
                store.event(account.id(), "LINK_REISSUED", actorMemberId, List.of("token_hash", "expires_at"));
                auditLog.record("accounts :: link-reissued", AuditPayload.of("accountId", account.id())
                    .withId("memberId", account.memberId()).withId("actorId", actorMemberId)
                    .withFields(List.of("token_hash", "expires_at")));
            }
        });

        String recipient = members.get(account.memberId()).getPrivateEmails().stream()
            .filter(e -> e != null && !e.isBlank()).findFirst().map(String::strip).orElse(null);
        String dispatch = "NO_EMAIL";

        if (recipient != null) {
            MailDispatch result = mail.sendAfterCommit(new MailMessage(recipient, SUBJECT,
                mailBody(address, properties.activationUrl(token), expiresAt), MAIL_PURPOSE,
                "workspace-account:" + account.id()));
            dispatch = result.name();
        }

        String kind = "SCHEDULED".equals(dispatch) ? "LINK_SENT" : "LINK_NOT_SENT";
        tx.executeWithoutResult(status -> store.event(account.id(), kind, actorMemberId, List.of("private_emails")));

        return new Invitation(dispatch, expiresAt);
    }

    private static String mailBody(@Nullable String address, String url, Instant expiresAt) {
        return """
            Dzień dobry,

            w Stowarzyszeniu Młodzi Razem założyliśmy dla Ciebie konto organizacyjne: %s

            Aby je uruchomić, ustaw hasło pod tym adresem:

            %s

            Link jest jednorazowy i ważny do %s. Nie przekazuj go nikomu.

            Ta wiadomość została wysłana automatycznie — nie odpowiadaj na nią.
            """.formatted(address, url, MAIL_EXPIRY_FORMAT.format(expiresAt.atZone(MAIL_ZONE)));
    }

    private Optional<WorkspaceAccountStore.Account> openAccount(String token) {
        if (!TOKEN_SHAPE.matcher(token).matches()) {
            return Optional.empty();
        }

        return store.peekToken(sha256Hex(token), clock.instant()).flatMap(store::byId)
            .filter(a -> STATE_CREATED.equals(a.state()) && a.address() != null);
    }

    private String reserveAddress(long accountId, TMember member) {
        String domain = port.domain();
        String[] names = names(member);
        String given = names[0];
        String family = names[1];

        for (int index = 0; index <= MAX_ADDRESS_INDEX; index++) {
            Optional<String> candidate = WorkspaceAddressGenerator.address(given, family, index, domain);

            if (candidate.isEmpty()) {
                throw new AccountFailure("NAME_UNUSABLE");
            }

            String address = candidate.get();

            if (taken(address)) {
                continue;
            }

            try {
                store.setAddress(accountId, address, clock.instant());
                return address;
            } catch (DuplicateKeyException e) {
                continue;
            }
        }

        throw new AccountFailure("NO_FREE_ADDRESS");
    }

    private boolean taken(String address) {
        return store.addressReserved(address)
            || store.memberEmailExists(address)
            || port.addressTaken(address);
    }

    private static String[] names(TMember member) {
        String given = WorkspaceAddressGenerator.part(member.getPreferredNameFirst()).isEmpty()
            ? member.getFormalNameFirst() : member.getPreferredNameFirst();
        String family = WorkspaceAddressGenerator.part(member.getPreferredNameLast()).isEmpty()
            ? member.getFormalNameLast() : member.getPreferredNameLast();

        return new String[]{given.strip(), family.strip()};
    }

    private void fail(WorkspaceAccountStore.Account account, String code) {
        Instant now = clock.instant();
        boolean exhausted = account.attempts() >= properties.maxAttempts() || TERMINAL_CODES.contains(code);

        if (!exhausted) {
            store.recordError(account.id(), safeCode(code), now);
            log.warn("workspace account {} not created yet: {}", account.id(), code);
            return;
        }

        tx.executeWithoutResult(status -> {
            if (store.markFailed(account.id(), safeCode(code), now)) {
                store.event(account.id(), "CREATE_FAILED", null, List.of("last_error_code"));
                auditLog.record("accounts :: create-failed", AuditPayload.of("accountId", account.id())
                    .withId("memberId", account.memberId()).withFields(List.of("last_error_code")));
            }
        });
        log.warn("workspace account {} given up: {}", account.id(), code);
    }

    private static String safeCode(String code) {
        return code.matches("^[A-Z0-9_.-]{1,64}$") ? code : "INTERNAL";
    }

    private void requireManager(long memberId, long actorMemberId) {
        if (!permissions.can(actorMemberId, PermissionType.DIRECTORY_USERS_MANAGE, memberId)
            && !permissions.can(actorMemberId, PermissionType.RECRUITMENT_MANAGE, memberId)) {
            throw new WorkspaceAccountException(Kind.FORBIDDEN, "ACCOUNTS_MANAGE_REQUIRED");
        }
    }

    static void validatePassword(@Nullable String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new WorkspaceAccountException(Kind.INVALID, "PASSWORD_TOO_SHORT");
        }

        if (password.length() > MAX_PASSWORD_LENGTH || !password.chars().allMatch(c -> c >= 0x20 && c <= 0x7e)) {
            throw new WorkspaceAccountException(Kind.INVALID, "PASSWORD_INVALID");
        }
    }

    private String randomPassword() {
        StringBuilder password = new StringBuilder();

        for (int i = 0; i < 32; i++) {
            password.append(PASSWORD_ALPHABET.charAt(random.nextInt(PASSWORD_ALPHABET.length())));
        }

        return password.toString();
    }

    static String sha256Hex(String value) {
        try {
            return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
