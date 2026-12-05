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

package org.mlodzirazem.panel.services.panelapi.googleauth.impl;

import lombok.extern.slf4j.Slf4j;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleAccess;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleGrantConnected;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleGrantView;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleGrants;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleUserTokens;
import org.mlodzirazem.panel.services.panelapi.googleauth.GrantStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
class DefaultGoogleUserTokens implements GoogleUserTokens, GoogleGrants {
    static final String CONNECTED_EVENT = "google-auth :: grant-connected";
    static final String REVOKED_EVENT = "google-auth :: grant-revoked";
    static final String REAUTH_EVENT = "google-auth :: grant-reauth-required";

    private static final Duration SAFETY_MARGIN = Duration.ofSeconds(60);

    private record Cached(String token, Instant expiresAt, Set<String> scopes) {
        @Override
        public String toString() {
            return "Cached[redacted]";
        }
    }

    private final boolean enabled;
    private final GrantStore store;
    private final TokenCipher cipher;
    private final GoogleTokenEndpoint endpoint;
    private final AuditLog auditLog;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final Map<Long, Cached> cache = new ConcurrentHashMap<>();
    private final Map<Long, Object> locks = new ConcurrentHashMap<>();

    DefaultGoogleUserTokens(boolean enabled, GrantStore store, TokenCipher cipher, GoogleTokenEndpoint endpoint,
                            AuditLog auditLog, TransactionTemplate transaction, Clock clock,
                            ApplicationEventPublisher events) {
        this.enabled = enabled;
        this.store = store;
        this.cipher = cipher;
        this.endpoint = endpoint;
        this.auditLog = auditLog;
        this.transaction = transaction;
        this.clock = clock;
        this.events = events;
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public Optional<GoogleAccess> access(long memberId, Set<String> requiredScopes) {
        if (!enabled) {
            return Optional.empty();
        }

        Optional<GrantStore.Row> found = store.find(memberId);

        if (found.isEmpty() || found.get().status() != GrantStatus.CONNECTED
            || !found.get().scopes().containsAll(requiredScopes)) {
            return Optional.empty();
        }

        GrantStore.Row row = found.get();

        synchronized (locks.computeIfAbsent(memberId, id -> new Object())) {
            Cached cached = cache.get(memberId);

            if (cached != null && cached.expiresAt().isAfter(clock.instant())) {
                return Optional.of(new GoogleAccess(cached.token(), row.email(), row.subject()));
            }

            return refresh(row).map(token -> new GoogleAccess(token, row.email(), row.subject()));
        }
    }

    private Optional<String> refresh(GrantStore.Row row) {
        byte[] ciphertext = row.ciphertext();
        byte[] nonce = row.nonce();

        if (ciphertext == null || nonce == null) {
            return Optional.empty();
        }

        String refreshToken;

        try {
            refreshToken = cipher.open(row.memberId(), ciphertext, nonce, row.keyVersion());
        } catch (IllegalStateException e) {
            log.warn("Google grant of member {} cannot be decrypted: {}", row.memberId(), e.getMessage());
            return Optional.empty();
        }

        GoogleTokenEndpoint.Refreshed refreshed;

        try {
            refreshed = endpoint.refresh(refreshToken);
        } catch (GoogleTokenEndpoint.InvalidGrantException e) {
            cache.remove(row.memberId());
            markReauthRequired(row.memberId());
            return Optional.empty();
        } catch (GoogleTokenEndpoint.UnavailableException e) {
            log.warn("Google token refresh failed for member {}: {}", row.memberId(), e.getMessage());
            return Optional.empty();
        }

        Instant now = clock.instant();
        Set<String> scopes = refreshed.scopes().isEmpty() ? new HashSet<>(row.scopes()) : new HashSet<>(refreshed.scopes());
        cache.put(row.memberId(), new Cached(refreshed.accessToken(),
            now.plusSeconds(refreshed.expiresInSeconds()).minus(SAFETY_MARGIN), scopes));

        transaction.executeWithoutResult(tx -> {
            store.touch(row.memberId(), now);

            if (refreshed.refreshToken() != null) {
                store.replaceToken(row.memberId(), cipher.seal(row.memberId(), refreshed.refreshToken()),
                    new TreeSet<>(scopes), now);
            }
        });

        return Optional.of(refreshed.accessToken());
    }

    private void markReauthRequired(long memberId) {
        transaction.executeWithoutResult(tx -> {
            if (store.markReauthRequired(memberId, clock.instant())) {
                auditLog.record(REAUTH_EVENT, AuditPayload.of("memberId", memberId));
            }
        });
    }

    @Override
    public GrantStatus status(long memberId) {
        if (!enabled) {
            return GrantStatus.MISSING;
        }

        return store.find(memberId).map(GrantStore.Row::status).orElse(GrantStatus.MISSING);
    }

    @Override
    public Set<Long> connectedMembers(String requiredScope) {
        if (!enabled) {
            return Set.of();
        }

        return Set.copyOf(store.connected(requiredScope));
    }

    @Override
    public GoogleGrantView view(long memberId) {
        if (!enabled) {
            return GoogleGrantView.MISSING;
        }

        return store.find(memberId)
                    .map(row -> new GoogleGrantView(row.status(),
                        row.status() == GrantStatus.CONNECTED ? row.scopes() : List.of(), row.grantedAt()))
                    .orElse(GoogleGrantView.MISSING);
    }

    @Override
    public Optional<GoogleGrantView> connect(long memberId, String subject, String email, String refreshToken,
                                             Collection<String> requestedScopes) {
        if (!enabled || refreshToken.isBlank()) {
            return Optional.empty();
        }

        GoogleTokenEndpoint.Refreshed check;

        try {
            check = endpoint.refresh(refreshToken);
        } catch (GoogleTokenEndpoint.InvalidGrantException e) {
            return Optional.empty();
        } catch (GoogleTokenEndpoint.UnavailableException e) {
            log.warn("Google grant of member {} could not be verified: {}", memberId, e.getMessage());
            return Optional.empty();
        }

        Set<String> granted = new TreeSet<>(check.scopes().isEmpty() ? requestedScopes : check.scopes());
        String effectiveToken = check.refreshToken() != null ? check.refreshToken() : refreshToken;
        Instant now = clock.instant();
        TokenCipher.Sealed sealed = cipher.seal(memberId, effectiveToken);

        synchronized (locks.computeIfAbsent(memberId, id -> new Object())) {
            transaction.executeWithoutResult(tx -> {
                store.upsert(memberId, subject, email, granted, sealed, now);
                auditLog.record(CONNECTED_EVENT, AuditPayload.of("memberId", memberId).withFields(granted));
                events.publishEvent(new GoogleGrantConnected(memberId));
            });

            cache.put(memberId, new Cached(check.accessToken(),
                now.plusSeconds(check.expiresInSeconds()).minus(SAFETY_MARGIN), Set.copyOf(granted)));
        }

        return Optional.of(view(memberId));
    }

    @Override
    public void revoke(long memberId) {
        if (!enabled) {
            return;
        }

        Optional<GrantStore.Row> found = store.find(memberId);

        if (found.isEmpty() || found.get().status() == GrantStatus.REVOKED) {
            return;
        }

        GrantStore.Row row = found.get();

        synchronized (locks.computeIfAbsent(memberId, id -> new Object())) {
            cache.remove(memberId);

            if (row.ciphertext() != null && row.nonce() != null) {
                try {
                    String token = cipher.open(memberId, row.ciphertext(), row.nonce(), row.keyVersion());

                    if (!endpoint.revoke(token)) {
                        log.warn("Google did not confirm revocation of the grant of member {}", memberId);
                    }
                } catch (IllegalStateException e) {
                    log.warn("Google grant of member {} cannot be decrypted for revocation: {}", memberId, e.getMessage());
                }
            }

            transaction.executeWithoutResult(tx -> {
                if (store.markRevoked(memberId, clock.instant())) {
                    auditLog.record(REVOKED_EVENT, AuditPayload.of("memberId", memberId));
                }
            });
        }
    }
}
