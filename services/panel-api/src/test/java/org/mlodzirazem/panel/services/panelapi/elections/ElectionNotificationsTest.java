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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationCenter;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationKind;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationView;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ElectionNotificationsTest extends ElectionTestBase {
    @Autowired
    NotificationCenter center;

    @Autowired
    ApplicationContext context;

    @AfterEach
    void cleanNotifications() {
        jdbc.execute("DELETE FROM notifications");
    }

    private void handle(Election election, ElectionEventType type, Map<String, Long> ids) throws Exception {
        Object sources = context.getBean("electionNotificationSources");
        Method method = sources.getClass().getDeclaredMethod("handle", ElectionEventRecorded.class);
        method.setAccessible(true);
        method.invoke(sources, new ElectionEventRecorded(election.id(), type, ids));
    }

    private void remind() throws Exception {
        Object sources = context.getBean("electionNotificationSources");
        Method method = sources.getClass().getDeclaredMethod("remind");
        method.setAccessible(true);
        method.invoke(sources);
    }

    private List<NotificationView> of(TMember member, NotificationKind kind) {
        return center.list(member.getId(), 0, 50, false).items().stream()
                     .filter(notification -> notification.kind() == kind)
                     .toList();
    }

    @Test
    void openingTheNominationsTellsTheElectorateOnceWithTheDeadlineAndTheLink() throws Exception {
        Election election = nominationsOpen();

        handle(election, ElectionEventType.NOMINATIONS_OPENED, Map.of());
        handle(election, ElectionEventType.NOMINATIONS_OPENED, Map.of());

        List<NotificationView> received = of(kandydat, NotificationKind.ELECTION_NOMINATIONS_OPENED);
        assertThat(received).hasSize(1);
        assertThat(received.getFirst().title()).contains("Wybory do ZO Mazowieckiego")
                                              .matches(".*\\d{2}\\.\\d{2}\\.\\d{4}.*");
        assertThat(received.getFirst().link()).isEqualTo("/wybory/" + election.id());
    }

    @Test
    void aCandidacyGoesToTheCommissionAndTheDecisionOnlyToTheCandidate() throws Exception {
        Election election = nominationsOpen();
        long question = elections.questions(election.id()).getFirst().id();
        Candidacy candidacy = elections.submitCandidacy(election.id(),
            candidacy(question, kandydat, ParityGroup.NON_FEMALE), chair.getId());

        handle(election, ElectionEventType.CANDIDACY_SUBMITTED, Map.of("candidacyId", candidacy.id()));

        assertThat(of(chair, NotificationKind.ELECTION_CANDIDACY_SUBMITTED)).hasSize(1);
        assertThat(of(kandydat, NotificationKind.ELECTION_CANDIDACY_SUBMITTED)).isEmpty();

        elections.recordConsent(election.id(), candidacy.id(), kandydat.getId());
        move(election.id(), ElectionState.VERIFICATION);
        elections.verifyCandidacy(election.id(), candidacy.id(),
            new VerifyCandidacy(VerificationDecision.ACCEPTED, "KKW/7/2026", null), chair.getId());
        handle(election, ElectionEventType.CANDIDACY_VERIFIED, Map.of("candidacyId", candidacy.id()));

        assertThat(of(kandydat, NotificationKind.ELECTION_CANDIDACY_DECIDED)).hasSize(1);
        assertThat(of(chair, NotificationKind.ELECTION_CANDIDACY_DECIDED)).isEmpty();
    }

    @Test
    void theNominationsReminderComesOnceInTheLastTwoDays() throws Exception {
        Election election = nominationsOpen();

        remind();
        assertThat(of(kandydat, NotificationKind.ELECTION_NOMINATIONS_CLOSING)).isEmpty();

        jdbc.update("UPDATE elections SET nominations_close_at = now() + interval '1 day' WHERE id = ?", election.id());
        remind();
        remind();

        assertThat(of(kandydat, NotificationKind.ELECTION_NOMINATIONS_CLOSING)).hasSize(1);
    }

    @Test
    void cancellingADraftThatWasNeverAnnouncedTellsNobody() throws Exception {
        Election election = preparedDraft();
        elections.transition(election.id(),
            new ElectionTransition(ElectionState.CANCELLED, "Pomyłka", "KKW/9/2026"), chair.getId());

        handle(election, ElectionEventType.CANCELLED, Map.of());

        assertThat(of(kandydat, NotificationKind.ELECTION_CANCELLED)).isEmpty();
    }
}
