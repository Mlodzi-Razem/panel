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
import org.junit.jupiter.api.BeforeEach;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

@SpringBootTest
@PostgresTest
abstract class ElectionTestBase extends DomainTestSupport {
    @Autowired
    ElectionService elections;

    TBody kkw;
    TMember chair;
    TMember vice;
    TMember secretary;
    TMember commissionMember;
    TMember kandydat;

    @BeforeEach
    void commission() {
        kkw = body("electoral-commission");
        chair = newMember("Cezary", "Przewodniczacy", "mazowieckie");
        grant(chair, kkw, "CHAIR");
        vice = newMember("Wiktor", "Zastepca", "mazowieckie");
        grant(vice, kkw, "VICE_CHAIR");
        secretary = newMember("Sylwia", "Sekretarz", "mazowieckie");
        grant(secretary, kkw, "SECRETARY");
        commissionMember = newMember("Marek", "Czlonek", "mazowieckie");
        grant(commissionMember, kkw, "MEMBER");
        kandydat = newMember("Kamil", "Kandydat", "mazowieckie");
    }

    @AfterEach
    void cleanElections() {
        jdbc.execute("TRUNCATE TABLE elections CASCADE");
        jdbc.execute("DELETE FROM body_function_grants WHERE permission_type::text LIKE 'ELECTIONS%'");
    }

    Election draft() {
        return elections.createDraft(new NewElection("Wybory do ZO Mazowieckiego", ElectionKind.BODY, null, kkw.getId(),
            "KKW/1/2026"), chair.getId());
    }

    ElectionSchedule schedule() {
        Instant now = Instant.now();

        return new ElectionSchedule(now.minus(1, ChronoUnit.DAYS), now.plus(5, ChronoUnit.DAYS),
            now.plus(10, ChronoUnit.DAYS), now.plus(11, ChronoUnit.DAYS), now.plus(18, ChronoUnit.DAYS),
            now.plus(19, ChronoUnit.DAYS));
    }

    List<QuestionDraft> questions() {
        return List.of(new QuestionDraft("Zarzad Okregu Mazowieckiego", board("mazowieckie").getId(),
            memberType(BodyKind.DISTRICT_BOARD, "MEMBER").getId(), 3, 0, 3));
    }

    SetParameters parameters() {
        return new SetParameters(board("mazowieckie").getId(), 3, 5, LocalDate.now(), false, null, null, null, null);
    }

    NewCandidacy candidacy(long question, TMember candidate, ParityGroup group) {
        return new NewCandidacy(question, candidate.getId(), group);
    }

    List<Long> trusteeIds() {
        return List.of(chair.getId(), vice.getId(), secretary.getId());
    }

    Election preparedDraft() {
        Election election = draft();

        elections.setSchedule(election.id(), new ScheduleChange(schedule(), null, null), chair.getId());
        elections.setQuestions(election.id(), questions(), chair.getId());
        elections.setParameters(election.id(), parameters(), chair.getId());
        elections.setTrustees(election.id(), trusteeIds(), chair.getId());

        return elections.get(election.id());
    }

    Election nominationsOpen() {
        Election election = preparedDraft();

        return move(election.id(), ElectionState.NOMINATIONS_OPEN);
    }

    Election move(long electionId, ElectionState target) {
        if (target == ElectionState.READY && elections.roll(electionId) == null) {
            elections.freezeRoll(electionId, "KKW/3/2026", chair.getId());
        }

        return elections.transition(electionId, new ElectionTransition(target, null, null), chair.getId());
    }
}
