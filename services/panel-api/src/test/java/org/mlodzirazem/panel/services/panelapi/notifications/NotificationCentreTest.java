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

package org.mlodzirazem.panel.services.panelapi.notifications;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.bodies.BodyMembershipChanged;
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.mlodzirazem.panel.services.panelapi.recruitment.RecruitmentCaseStatusChanged;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.RecruitmentCaseStatus;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@PostgresTest
class NotificationCentreTest extends DomainTestSupport {
    @Autowired
    NotificationPublisher publisher;

    @Autowired
    NotificationCenter center;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    TransactionTemplate tx;

    @AfterEach
    void clean() {
        jdbc.execute("DELETE FROM notifications");
        jdbc.execute("DELETE FROM notification_preferences");
    }

    private long countFor(TMember member) {
        Long count = jdbc.queryForObject("SELECT count(*) FROM notifications WHERE recipient_member_id = ?", Long.class,
            member.getId());
        return count == null ? 0 : count;
    }

    private int publishInTx(NotificationRequest request) {
        Integer created = tx.execute(status -> publisher.publish(request));
        return created == null ? 0 : created;
    }

    private NotificationRequest newCase(long districtId, long caseId) {
        return new NotificationRequest(NotificationKind.RECRUITMENT_NEW_CASE,
            Audience.WithPermission.districtBoard(PermissionType.RECRUITMENT_MANAGE, districtId), caseId,
            Map.of("number", Long.toString(caseId)));
    }

    @Test
    void aZoMemberIsToldAboutTheOwnDistrictOnly() {
        TMember mazovian = newMember("Ewa", "Mazowiecka", "mazowieckie");
        grant(mazovian, board("mazowieckie"), "COORDINATOR");
        TMember silesian = newMember("Jan", "Slaski", "slaskie");
        grant(silesian, board("slaskie"), "COORDINATOR");

        int created = tx.execute(status -> publisher.publish(newCase(district("mazowieckie").getId(), 123)));

        assertThat(created).isEqualTo(1);
        assertThat(countFor(mazovian)).isEqualTo(1);
        assertThat(countFor(silesian)).isZero();
    }

    @Test
    void theSameEventIsToldOncePerDayAndTheTitleHasTheNumberAndNoPerson() {
        TMember zo = newMember("Ewa", "Mazowiecka", "mazowieckie");
        grant(zo, board("mazowieckie"), "COORDINATOR");
        long districtId = district("mazowieckie").getId();

        assertThat(publishInTx(newCase(districtId, 7))).isEqualTo(1);
        assertThat(publishInTx(newCase(districtId, 7))).isZero();
        assertThat(publishInTx(newCase(districtId, 8))).isEqualTo(1);

        NotificationPage page = center.list(zo.getId(), 0, 10, false);

        assertThat(page.totalItems()).isEqualTo(2);
        assertThat(page.unreadCount()).isEqualTo(2);
        assertThat(page.items()).extracting(NotificationView::title)
            .contains("Nowe zgłoszenie rekrutacyjne nr 7 w Twoim okręgu")
            .allSatisfy(title -> assertThat(title).doesNotContain("Ewa", "Mazowiecka", "@"));
        assertThat(page.items().getFirst().link()).startsWith("/rekrutacja/");
    }

    @Test
    void parametersThatCouldBePersonalAreRefusedBeforeAnythingIsStored() {
        TMember zk = newMember("Zk", "Secretary", "slaskie");
        grant(zk, body("national-board"), "SECRETARY");
        Audience audience = new Audience.OfMember(zk.getId());

        assertThatThrownBy(() -> publisher.publish(new NotificationRequest(NotificationKind.RECRUITMENT_NEW_CASE,
            audience, 1L, Map.of("number", "1", "candidate", "Jan Kowalski"))))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> publisher.publish(new NotificationRequest(NotificationKind.RECRUITMENT_NEW_CASE,
            audience, 1L, Map.of("number", "jan.kowalski@example.org"))))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> publisher.publish(new NotificationRequest(NotificationKind.ANNOUNCEMENT_PUBLISHED,
            audience, 1L, Map.of("organ", "kontakt: jan@example.org"))))
            .isInstanceOf(IllegalArgumentException.class);
        assertThat(countFor(zk)).isZero();
    }

    @Test
    void aNotificationIsAppendOnlyExceptForBeingReadOnce() {
        TMember zk = newMember("Zk", "Secretary", "slaskie");
        grant(zk, body("national-board"), "SECRETARY");
        tx.executeWithoutResult(s -> publisher.publish(new NotificationRequest(NotificationKind.RECRUITMENT_ZK_VOTING,
            new Audience.WithPermission(PermissionType.RECRUITMENT_APPROVE, null), 5L, Map.of("number", "5"))));
        long id = center.list(zk.getId(), 0, 10, false).items().getFirst().id();

        assertThatThrownBy(() -> jdbc.update("UPDATE notifications SET kind = 'MENTION' WHERE id = ?", id))
            .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE notifications SET params = '{}'::jsonb WHERE id = ?", id))
            .isInstanceOf(DataAccessException.class);

        center.markRead(zk.getId(), id);

        assertThat(center.unreadCount(zk.getId())).isZero();
        assertThatThrownBy(() -> jdbc.update("UPDATE notifications SET read_at = NULL WHERE id = ?", id))
            .isInstanceOf(DataAccessException.class);
    }

    @Test
    void aMemberCannotReadSomebodyElsesNotification() {
        TMember a = newMember("A", "Aaa", "mazowieckie");
        TMember b = newMember("B", "Bbb", "mazowieckie");
        tx.executeWithoutResult(s -> publisher.publish(new NotificationRequest(NotificationKind.FEE_ARREARS,
            new Audience.OfMember(a.getId()), a.getId(), Map.of())));
        long id = center.list(a.getId(), 0, 10, false).items().getFirst().id();

        assertThatThrownBy(() -> center.markRead(b.getId(), id)).isInstanceOf(NotFoundException.class);
        assertThat(center.markAllRead(b.getId())).isZero();
        assertThat(center.markAllRead(a.getId())).isEqualTo(1);
    }

    @Test
    void mandatoryCategoriesKeepThePanelChannelAndOptionalOnesCanBeMuted() {
        TMember member = newMember("A", "Aaa", "mazowieckie");

        assertThatThrownBy(() -> center.savePreferences(member.getId(), List.of(new PreferenceChange(
            NotificationCategory.RECRUITMENT_DEADLINES, NotificationChannel.PANEL, DeliveryMode.OFF))))
            .isInstanceOf(RuleViolationException.class);
        assertThatThrownBy(() -> center.savePreferences(member.getId(), List.of(new PreferenceChange(
            NotificationCategory.FEES, NotificationChannel.CHAT, DeliveryMode.DIGEST))))
            .isInstanceOf(RuleViolationException.class);

        center.savePreferences(member.getId(), List.of(new PreferenceChange(
            NotificationCategory.FEES, NotificationChannel.PANEL, DeliveryMode.OFF)));

        tx.executeWithoutResult(s -> publisher.publish(new NotificationRequest(NotificationKind.FEE_ARREARS,
            new Audience.OfMember(member.getId()), member.getId(), Map.of())));
        assertThat(countFor(member)).isZero();

        tx.executeWithoutResult(s -> publisher.publish(new NotificationRequest(NotificationKind.MANDATE_GRANTED,
            new Audience.OfMember(member.getId()), 1L, Map.of("organ", "Zarząd Krajowy"))));
        assertThat(countFor(member)).isEqualTo(1);
        assertThat(center.preferences(member.getId()))
            .filteredOn(p -> p.category() == NotificationCategory.RECRUITMENT_DEADLINES)
            .singleElement().satisfies(p -> {
                assertThat(p.mandatory()).isTrue();
                assertThat(p.modes().get(NotificationChannel.PANEL)).isEqualTo(DeliveryMode.INSTANT);
            });
    }

    @Test
    void aMandateChangeToldToTheHolderAndTheOrganButNotTwiceToTheHolder() {
        TMember holder = newMember("Hol", "Der", "mazowieckie");
        TMember colleague = newMember("Col", "League", "mazowieckie");
        long boardId = board("mazowieckie").getId();
        grant(holder, board("mazowieckie"), "COORDINATOR");
        grant(colleague, board("mazowieckie"), "MEMBER");

        tx.executeWithoutResult(s -> events.publishEvent(new BodyMembershipChanged(
            BodyMembershipChanged.Change.CREATED, 1L, holder.getId(), boardId, 1L, LocalDate.now(), null)));

        assertThat(center.list(holder.getId(), 0, 10, false).items()).extracting(NotificationView::kind)
            .containsExactly(NotificationKind.MANDATE_GRANTED);
        assertThat(center.list(colleague.getId(), 0, 10, false).items()).extracting(NotificationView::kind)
            .containsExactly(NotificationKind.ORGAN_COMPOSITION_CHANGED);
    }

    @Test
    void recruitmentStageChangesReachTheRightBoardsWithoutCandidateData() {
        TMember zo = newMember("Zo", "Member", "mazowieckie");
        grant(zo, board("mazowieckie"), "COORDINATOR");
        TMember otherZo = newMember("Oth", "Er", "slaskie");
        grant(otherZo, board("slaskie"), "COORDINATOR");
        TMember zk = newMember("Zk", "Secretary", "slaskie");
        grant(zk, body("national-board"), "SECRETARY");
        long district = district("mazowieckie").getId();

        tx.executeWithoutResult(s -> {
            events.publishEvent(new RecruitmentCaseStatusChanged(55, district, null, RecruitmentCaseStatus.NEW));
            events.publishEvent(new RecruitmentCaseStatusChanged(55, district, RecruitmentCaseStatus.PROBATION,
                RecruitmentCaseStatus.ZO_RECOMMENDED));
        });

        assertThat(center.list(zo.getId(), 0, 10, false).items()).extracting(NotificationView::kind)
            .containsExactly(NotificationKind.RECRUITMENT_NEW_CASE);
        assertThat(center.list(zk.getId(), 0, 10, false).items()).extracting(NotificationView::kind)
            .containsExactly(NotificationKind.RECRUITMENT_ZO_RECOMMENDATION);
        assertThat(countFor(otherZo)).isZero();
    }
}
