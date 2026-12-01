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

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.googleauth.GrantStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Array;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Component
class GrantStore {
    record Row(
        long memberId,
        String subject,
        String email,
        List<String> scopes,
        byte @Nullable [] ciphertext,
        byte @Nullable [] nonce,
        int keyVersion,
        GrantStatus status,
        Instant grantedAt
    ) {
        @Override
        public String toString() {
            return "Row[memberId=" + memberId + ", status=" + status + ']';
        }
    }

    private final JdbcTemplate jdbc;

    GrantStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Optional<Row> find(long memberId) {
        return jdbc.query("""
                SELECT member_id, google_subject, google_email, scopes, refresh_token_enc, token_nonce, key_version,
                       status, granted_at
                FROM google_oauth_grants WHERE member_id = ?
                """,
            (rs, i) -> new Row(
                rs.getLong("member_id"),
                rs.getString("google_subject"),
                rs.getString("google_email"),
                scopes(rs.getArray("scopes")),
                rs.getBytes("refresh_token_enc"),
                rs.getBytes("token_nonce"),
                rs.getInt("key_version"),
                GrantStatus.valueOf(rs.getString("status")),
                rs.getTimestamp("granted_at").toInstant()),
            memberId).stream().findFirst();
    }

    void upsert(long memberId, String subject, String email, Collection<String> scopes, TokenCipher.Sealed sealed,
                Instant now) {
        jdbc.update(con -> {
            var ps = con.prepareStatement("""
                INSERT INTO google_oauth_grants (member_id, google_subject, google_email, scopes, refresh_token_enc,
                                                 token_nonce, key_version, status, granted_at, last_used_at,
                                                 revoked_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'CONNECTED', ?, NULL, NULL, ?)
                ON CONFLICT (member_id) DO UPDATE
                SET google_subject = EXCLUDED.google_subject, google_email = EXCLUDED.google_email,
                    scopes = EXCLUDED.scopes, refresh_token_enc = EXCLUDED.refresh_token_enc,
                    token_nonce = EXCLUDED.token_nonce, key_version = EXCLUDED.key_version, status = 'CONNECTED',
                    granted_at = EXCLUDED.granted_at, last_used_at = NULL, revoked_at = NULL,
                    updated_at = EXCLUDED.updated_at
                """);
            ps.setLong(1, memberId);
            ps.setString(2, subject);
            ps.setString(3, email);
            ps.setArray(4, con.createArrayOf("text", scopes.toArray()));
            ps.setBytes(5, sealed.ciphertext());
            ps.setBytes(6, sealed.nonce());
            ps.setInt(7, sealed.keyVersion());
            ps.setTimestamp(8, java.sql.Timestamp.from(now));
            ps.setTimestamp(9, java.sql.Timestamp.from(now));
            return ps;
        });
    }

    void replaceToken(long memberId, TokenCipher.Sealed sealed, Collection<String> scopes, Instant now) {
        jdbc.update(con -> {
            var ps = con.prepareStatement("""
                UPDATE google_oauth_grants
                SET refresh_token_enc = ?, token_nonce = ?, key_version = ?, scopes = ?, updated_at = ?
                WHERE member_id = ? AND status = 'CONNECTED'
                """);
            ps.setBytes(1, sealed.ciphertext());
            ps.setBytes(2, sealed.nonce());
            ps.setInt(3, sealed.keyVersion());
            ps.setArray(4, con.createArrayOf("text", scopes.toArray()));
            ps.setTimestamp(5, java.sql.Timestamp.from(now));
            ps.setLong(6, memberId);
            return ps;
        });
    }

    boolean markReauthRequired(long memberId, Instant now) {
        return jdbc.update("""
            UPDATE google_oauth_grants
            SET status = 'REAUTH_REQUIRED', refresh_token_enc = NULL, token_nonce = NULL, updated_at = ?
            WHERE member_id = ? AND status = 'CONNECTED'
            """, java.sql.Timestamp.from(now), memberId) > 0;
    }

    boolean markRevoked(long memberId, Instant now) {
        return jdbc.update("""
            UPDATE google_oauth_grants
            SET status = 'REVOKED', refresh_token_enc = NULL, token_nonce = NULL, revoked_at = ?, updated_at = ?
            WHERE member_id = ? AND status <> 'REVOKED'
            """, java.sql.Timestamp.from(now), java.sql.Timestamp.from(now), memberId) > 0;
    }

    void touch(long memberId, Instant now) {
        jdbc.update("UPDATE google_oauth_grants SET last_used_at = ? WHERE member_id = ?",
            java.sql.Timestamp.from(now), memberId);
    }

    List<Long> connected(String scope) {
        return jdbc.queryForList("SELECT member_id FROM google_oauth_grants WHERE status = 'CONNECTED' AND ? = ANY(scopes)",
            Long.class, scope);
    }

    private static List<String> scopes(@Nullable Array array) throws SQLException {
        if (array == null) {
            return List.of();
        }

        return List.of((String[]) array.getArray());
    }
}
