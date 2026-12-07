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

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
class WorkspaceAccountStore {
    record Account(long id, long memberId, @Nullable String address, @Nullable String googleUserId, String state,
                   int attempts, @Nullable String lastErrorCode, @Nullable Instant activatedAt) {
        @Override
        public String toString() {
            return "Account[id=" + id + ']';
        }
    }

    private final JdbcClient jdbc;

    void insertPending(long memberId) {
        jdbc.sql("INSERT INTO workspace_accounts (member_id) VALUES (:member) ON CONFLICT (member_id) DO NOTHING")
            .param("member", memberId).update();
    }

    Optional<Account> byMember(long memberId) {
        return jdbc.sql("SELECT * FROM workspace_accounts WHERE member_id = :id").param("id", memberId)
            .query(WorkspaceAccountStore::map).optional();
    }

    Optional<Account> byId(long id) {
        return jdbc.sql("SELECT * FROM workspace_accounts WHERE id = :id").param("id", id)
            .query(WorkspaceAccountStore::map).optional();
    }

    List<Long> due(Instant now, int maxAttempts, int limit) {
        return jdbc.sql("SELECT id FROM workspace_accounts WHERE state = 'PENDING' AND next_attempt_at <= :now "
                + "AND attempts < :max ORDER BY next_attempt_at, id LIMIT :limit")
            .param("now", Timestamp.from(now)).param("max", maxAttempts).param("limit", limit)
            .query(Long.class).list();
    }

    boolean claim(long id, int maxAttempts, Instant now, Duration delay) {
        return jdbc.sql("UPDATE workspace_accounts SET attempts = attempts + 1, next_attempt_at = :next, updated_at = :now "
                + "WHERE id = :id AND state = 'PENDING' AND next_attempt_at <= :now AND attempts < :max")
            .param("next", Timestamp.from(now.plus(delay))).param("now", Timestamp.from(now)).param("id", id)
            .param("max", maxAttempts).update() == 1;
    }

    boolean addressReserved(String address) {
        return jdbc.sql("SELECT count(*) FROM workspace_accounts WHERE address = :address")
            .param("address", address).query(Long.class).single() > 0;
    }

    boolean memberEmailExists(String address) {
        return jdbc.sql("SELECT count(*) FROM member_emails WHERE email = :address")
            .param("address", address).query(Long.class).single() > 0;
    }

    void setAddress(long id, @Nullable String address, Instant now) {
        jdbc.sql("UPDATE workspace_accounts SET address = :address, updated_at = :now WHERE id = :id AND state = 'PENDING'")
            .param("address", address).param("now", Timestamp.from(now)).param("id", id).update();
    }

    void markCreated(long id, String googleUserId, Instant now) {
        jdbc.sql("UPDATE workspace_accounts SET state = 'CREATED', google_user_id = :google, last_error_code = NULL, "
                + "updated_at = :now WHERE id = :id AND state = 'PENDING'")
            .param("google", googleUserId).param("now", Timestamp.from(now)).param("id", id).update();
    }

    void recordError(long id, String code, Instant now) {
        jdbc.sql("UPDATE workspace_accounts SET last_error_code = :code, updated_at = :now WHERE id = :id")
            .param("code", code).param("now", Timestamp.from(now)).param("id", id).update();
    }

    boolean markFailed(long id, String code, Instant now) {
        return jdbc.sql("UPDATE workspace_accounts SET state = 'FAILED', last_error_code = :code, updated_at = :now "
                + "WHERE id = :id AND state = 'PENDING'")
            .param("code", code).param("now", Timestamp.from(now)).param("id", id).update() == 1;
    }

    boolean markActivated(long id, Instant now) {
        return jdbc.sql("UPDATE workspace_accounts SET state = 'ACTIVATED', activated_at = :now, updated_at = :now "
                + "WHERE id = :id AND state = 'CREATED'")
            .param("now", Timestamp.from(now)).param("id", id).update() == 1;
    }

    void insertToken(long accountId, String hash, Instant expiresAt, Instant now) {
        jdbc.sql("INSERT INTO workspace_activation_tokens (account_id, token_hash, expires_at, created_at) "
                + "VALUES (:account, :hash, :expires, :now)")
            .param("account", accountId).param("hash", hash).param("expires", Timestamp.from(expiresAt))
            .param("now", Timestamp.from(now)).update();
    }

    void revokeOpenTokens(long accountId, Instant now) {
        jdbc.sql("UPDATE workspace_activation_tokens SET revoked_at = :now "
                + "WHERE account_id = :account AND used_at IS NULL AND revoked_at IS NULL")
            .param("now", Timestamp.from(now)).param("account", accountId).update();
    }

    Optional<Long> peekToken(String hash, Instant now) {
        return jdbc.sql("SELECT account_id FROM workspace_activation_tokens WHERE token_hash = :hash "
                + "AND used_at IS NULL AND revoked_at IS NULL AND expires_at > :now")
            .param("hash", hash).param("now", Timestamp.from(now)).query(Long.class).optional();
    }

    Optional<Long> claimToken(String hash, Instant now) {
        return jdbc.sql("UPDATE workspace_activation_tokens SET used_at = :now WHERE token_hash = :hash "
                + "AND used_at IS NULL AND revoked_at IS NULL AND expires_at > :now RETURNING account_id")
            .param("hash", hash).param("now", Timestamp.from(now)).query(Long.class).optional();
    }

    void releaseToken(String hash) {
        jdbc.sql("UPDATE workspace_activation_tokens SET used_at = NULL WHERE token_hash = :hash")
            .param("hash", hash).update();
    }

    Optional<Instant> openInvitationExpiry(long accountId, Instant now) {
        return jdbc.sql("SELECT max(expires_at) FROM workspace_activation_tokens WHERE account_id = :account "
                + "AND used_at IS NULL AND revoked_at IS NULL AND expires_at > :now")
            .param("account", accountId).param("now", Timestamp.from(now))
            .query((rs, row) -> Optional.ofNullable(rs.getTimestamp(1)).map(Timestamp::toInstant))
            .single();
    }

    void event(long accountId, String kind, @Nullable Long actorMemberId, List<String> fields) {
        jdbc.sql("INSERT INTO workspace_account_events (account_id, kind, actor_member_id, fields) "
                + "VALUES (:account, :kind, :actor, string_to_array(CAST(:fields AS text), ','))")
            .param("account", accountId).param("kind", kind).param("actor", actorMemberId)
            .param("fields", String.join(",", fields)).update();
    }

    private static Account map(ResultSet rs, int row) throws SQLException {
        Timestamp activated = rs.getTimestamp("activated_at");

        return new Account(rs.getLong("id"), rs.getLong("member_id"), rs.getString("address"),
            rs.getString("google_user_id"), rs.getString("state"), rs.getInt("attempts"),
            rs.getString("last_error_code"), activated == null ? null : activated.toInstant());
    }
}
