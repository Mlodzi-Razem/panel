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
package org.mlodzirazem.panel.services.panelapi.elections;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ElectionSchemaTest extends ElectionTestBase {
    private long insertElection() {
        return jdbc.queryForObject("INSERT INTO elections (title, kind, kkw_body_id, decision_reference)"
            + " VALUES ('Wybory', 'BODY', ?, 'KKW/1') RETURNING id", Long.class, kkw.getId());
    }

    private long insertQuestion(long electionId, int ordinal) {
        return jdbc.queryForObject("INSERT INTO election_questions (election_id, ordinal, title, seats, max_choices)"
            + " VALUES (?, ?, 'Pytanie', 3, 3) RETURNING id", Long.class, electionId, ordinal);
    }

    private long insertCandidacy(long electionId, long questionId, long memberId, boolean consent) {
        return jdbc.queryForObject("INSERT INTO election_candidacies (election_id, question_id, candidate_member_id,"
                + " submitted_by_member_id, consent_at) VALUES (?, ?, ?, ?, " + (consent ? "now()" : "NULL")
                + ") RETURNING id", Long.class, electionId, questionId, memberId, chair.getId());
    }

    @Test
    void electionEventsAreInsertOnly() {
        long election = insertElection();
        jdbc.update("INSERT INTO election_events (election_id, event_type) VALUES (?, 'DRAFT_CREATED')", election);

        assertThatThrownBy(() -> jdbc.update("UPDATE election_events SET event_type = 'OPENED' WHERE election_id = ?",
            election)).isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM election_events WHERE election_id = ?", election))
            .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM election_events WHERE election_id = ?", Integer.class,
            election)).isEqualTo(1);
    }

    @Test
    void theElectoralRollIsInsertOnlyAndLoginsAreLowerCaseAddresses() {
        long election = insertElection();
        long snapshot = jdbc.queryForObject("INSERT INTO election_roll_snapshots (election_id, policy_code,"
            + " decision_reference, entries_count) VALUES (?, 'UNDECIDED', 'KKW/2', 1) RETURNING id", Long.class,
            election);
        jdbc.update("INSERT INTO election_roll_entries (snapshot_id, member_id, login) VALUES (?, ?, 'ada.nowak@example.org')",
            snapshot, kandydat.getId());

        assertThatThrownBy(() -> jdbc.update("UPDATE election_roll_entries SET login = 'inny@example.org'"
            + " WHERE snapshot_id = ?", snapshot)).isInstanceOf(DataAccessException.class)
            .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM election_roll_entries WHERE snapshot_id = ?", snapshot))
            .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("UPDATE election_roll_snapshots SET entries_count = 2 WHERE id = ?",
            snapshot)).isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM election_roll_snapshots WHERE id = ?", snapshot))
            .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO election_roll_entries (snapshot_id, member_id, login)"
            + " VALUES (?, ?, 'Wielkie.Litery@example.org')", snapshot, chair.getId()))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO election_roll_snapshots (election_id, policy_code,"
            + " decision_reference, entries_count) VALUES (?, 'UNDECIDED', 'KKW/3', 0)", election))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theVerificationDecisionOfAnyCandidacyIsImmutable() {
        long election = insertElection();
        long question = insertQuestion(election, 1);
        long candidacy = insertCandidacy(election, question, kandydat.getId(), true);

        jdbc.update("UPDATE election_candidacies SET verification_decision = 'ACCEPTED', verification_decided_at = now(),"
            + " verification_decided_by_member_id = ?, verification_decision_reference = 'KKW/4' WHERE id = ?",
            chair.getId(), candidacy);

        assertThatThrownBy(() -> jdbc.update("UPDATE election_candidacies SET verification_decision = 'REJECTED'"
            + " WHERE id = ?", candidacy)).isInstanceOf(DataAccessException.class)
            .hasMessageContaining("immutable");
        assertThatThrownBy(() -> jdbc.update("UPDATE election_candidacies SET verification_decision_reference = 'KKW/5'"
            + " WHERE id = ?", candidacy)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE election_candidacies SET consent_at = now() + interval '1 day'"
            + " WHERE id = ?", candidacy)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE election_candidacies SET candidate_member_id = ? WHERE id = ?",
            chair.getId(), candidacy)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM election_candidacies WHERE id = ?", candidacy))
            .isInstanceOf(DataAccessException.class);
    }

    @Test
    void aCandidateStandsOncePerQuestionAndIsAcceptedOnlyWithConsent() {
        long election = insertElection();
        long question = insertQuestion(election, 1);
        long candidacy = insertCandidacy(election, question, kandydat.getId(), false);

        assertThatThrownBy(() -> insertCandidacy(election, question, kandydat.getId(), false))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE election_candidacies SET verification_decision = 'ACCEPTED',"
            + " verification_decided_at = now(), verification_decided_by_member_id = ?,"
            + " verification_decision_reference = 'KKW/6' WHERE id = ?", chair.getId(), candidacy))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE election_candidacies SET verification_decision = 'REJECTED'"
            + " WHERE id = ?", candidacy)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aCandidacyCannotPointAtAQuestionOfAnotherElection() {
        long first = insertElection();
        long second = insertElection();
        long question = insertQuestion(first, 1);

        assertThatThrownBy(() -> insertCandidacy(second, question, kandydat.getId(), false))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void questionsAreFixedOnceTheElectionLeavesDraft() {
        long election = insertElection();
        long question = insertQuestion(election, 1);
        jdbc.update("UPDATE elections SET state = 'NOMINATIONS_OPEN' WHERE id = ?", election);

        assertThatThrownBy(() -> insertQuestion(election, 2)).isInstanceOf(DataAccessException.class)
            .hasMessageContaining("fixed");
        assertThatThrownBy(() -> jdbc.update("UPDATE election_questions SET seats = 4 WHERE id = ?", question))
            .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM election_questions WHERE id = ?", question))
            .isInstanceOf(DataAccessException.class);
    }

    @Test
    void trusteesCarryOnlyTheTwoRolesAndAreFixedOnceTheElectionIsReady() {
        long election = insertElection();
        jdbc.update("INSERT INTO election_trustees (election_id, member_id, role) VALUES (?, ?, 'TRUSTEE')", election,
            chair.getId());

        assertThatThrownBy(() -> jdbc.update("INSERT INTO election_trustees (election_id, member_id, role)"
            + " VALUES (?, ?, 'SERVER')", election, vice.getId())).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO election_trustees (election_id, member_id, role)"
            + " VALUES (?, ?, 'TRUSTEE')", election, chair.getId())).isInstanceOf(DataIntegrityViolationException.class);

        jdbc.update("UPDATE elections SET state = 'READY' WHERE id = ?", election);

        assertThatThrownBy(() -> jdbc.update("INSERT INTO election_trustees (election_id, member_id, role)"
            + " VALUES (?, ?, 'TRUSTEE')", election, vice.getId())).isInstanceOf(DataAccessException.class)
            .hasMessageContaining("fixed");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM election_trustees WHERE election_id = ?", election))
            .isInstanceOf(DataAccessException.class);
    }

    @Test
    void theElectionRowRejectsInconsistentData() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO elections (title, kind, kkw_body_id, decision_reference,"
            + " trustee_threshold) VALUES ('T', 'BODY', ?, 'R', 1)", kkw.getId()))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO elections (title, kind, kkw_body_id, decision_reference)"
            + " VALUES ('T', 'DISTRICT_ASSEMBLY', ?, 'R')", kkw.getId()))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO elections (title, kind, kkw_body_id, decision_reference,"
            + " nominations_open_at, nominations_close_at) VALUES ('T', 'BODY', ?, 'R', now(), now() - interval '1 day')",
            kkw.getId())).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO elections (title, kind, kkw_body_id, decision_reference,"
            + " state) VALUES ('T', 'BODY', ?, 'R', 'ARCHIVED')", kkw.getId()))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theItProxyAndTheCommissionFormAForbiddenPair() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM body_template_incompatibilities i"
            + " JOIN body_templates a ON a.id = i.body_template_id"
            + " JOIN body_templates b ON b.id = i.other_body_template_id"
            + " WHERE (a.kind = 'NATIONAL_IT_PROXY' AND b.kind = 'ELECTORAL_COMMISSION')"
            + " OR (a.kind = 'ELECTORAL_COMMISSION' AND b.kind = 'NATIONAL_IT_PROXY')", Integer.class)).isEqualTo(1);
    }
}
