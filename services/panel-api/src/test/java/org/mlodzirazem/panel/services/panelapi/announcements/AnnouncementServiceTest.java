/*
 * Copyright (C) 2025 Stowarzyszenie Młodzi Razem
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

package org.mlodzirazem.panel.services.panelapi.announcements;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.core.error.DomainException;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Organ announcements: who publishes, the urgent notice, withdrawal instead of deletion, an audit trail of names. */
@SpringBootTest(properties = {"panel.community.chat-mode=demo", "panel.community.calendar-mode=demo", "panel.community.history-import-enabled=true"})
@PostgresTest
class AnnouncementServiceTest extends DomainTestSupport {
    @Autowired
    AnnouncementService service;

    private TMember zoMember;
    private TMember outsider;
    private TMember zkMember;
    private TBody zo;
    private TBody zk;

    @BeforeEach
    void setUp() {
        zoMember = newMember("Ada", "Zarzad", "mazowieckie");
        outsider = newMember("Olek", "Obserwator", "mazowieckie");
        zkMember = newMember("Zofia", "Krajowa", "mazowieckie");
        zo = board("mazowieckie");
        zk = body("national-board");
        grant(zoMember, zo, "MEMBER");
        grant(zkMember, zk, "SECRETARY");
    }

    @AfterEach
    void cleanAnnouncements() {
        jdbc.execute("TRUNCATE announcements");
    }

    private NewAnnouncement request(long bodyId, String title, LocalDate urgentUntil) {
        return new NewAnnouncement(bodyId, title, "Treść ogłoszenia", "https://example.org/uchwala", urgentUntil);
    }

    @Test
    void aMemberOfTheOrganPublishesAndOthersAreRefused() {
        Announcement published = service.publish(zoMember.getId(), false, request(zo.getId(), "Zebranie ZO", null));

        assertThat(published.bodyName()).isEqualTo(zo.getName());
        assertThat(published.authorLabel()).isEqualTo("Ada Z.");
        assertThat(published.urgent()).isFalse();

        assertThatThrownBy(() -> service.publish(outsider.getId(), false, request(zo.getId(), "Podszywanie", null)))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("ANNOUNCEMENT_NOT_ALLOWED"));
        assertThatThrownBy(() -> service.publish(zoMember.getId(), false, request(zk.getId(), "Cudzy organ", null)))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("ANNOUNCEMENT_NOT_ALLOWED"));

        assertThat(service.publishableBodies(zoMember.getId(), false)).extracting(AnnouncementBody::id).containsExactly(zo.getId());
        assertThat(service.publishableBodies(outsider.getId(), false)).isEmpty();
    }

    @Test
    void anAdminPublishesForAnyOrganAndOnlyOrgansAreOffered() {
        assertThat(service.publishableBodies(outsider.getId(), true))
            .extracting(AnnouncementBody::kind)
            .isNotEmpty()
            .allMatch(AnnouncementService.ORGAN_KINDS::contains)
            .contains(BodyKind.NATIONAL_BOARD, BodyKind.DISTRICT_BOARD);

        assertThat(service.publish(outsider.getId(), true, request(zk.getId(), "Komunikat ZK", null)).bodyId())
            .isEqualTo(zk.getId());
    }

    @Test
    void validatesTheInput() {
        assertThatThrownBy(() -> service.publish(zoMember.getId(), false, new NewAnnouncement(zo.getId(), "  ", null, null, null)))
            .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> service.publish(zoMember.getId(), false,
            new NewAnnouncement(zo.getId(), "Tytuł", null, "javascript:alert(1)", null)))
            .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> service.publish(zoMember.getId(), false,
            request(zo.getId(), "Wczoraj", LocalDate.now().minusDays(1))))
            .isInstanceOf(DomainException.class);
        assertThat(service.feed(10).items()).isEmpty();
    }

    @Test
    void theUrgentNoticeIsTheNewestAnnouncementStillUrgentToday() {
        service.publish(zoMember.getId(), false, request(zo.getId(), "Zwykłe", null));
        Announcement urgent = service.publish(zkMember.getId(), false, request(zk.getId(), "Pilne", LocalDate.now()));

        AnnouncementFeed feed = service.feed(10);

        assertThat(feed.urgent()).isNotNull();
        assertThat(feed.urgent().id()).isEqualTo(urgent.id());
        assertThat(feed.items()).extracting(Announcement::title).containsExactly("Pilne", "Zwykłe");

        // an announcement whose urgency ran out stays in the news but is no longer the banner (rows are never updated,
        // so the expired one is inserted as such)
        jdbc.update("INSERT INTO announcements (body_id, title, urgent_until, published_by_id) VALUES (?, 'Stare pilne', ?, ?)",
            zk.getId(), java.sql.Date.valueOf(LocalDate.now().minusDays(1)), zkMember.getId());
        service.withdraw(zkMember.getId(), false, urgent.id());
        AnnouncementFeed later = service.feed(10);
        assertThat(later.urgent()).isNull();
        assertThat(later.items()).extracting(Announcement::title).containsExactly("Stare pilne", "Zwykłe");
    }

    @Test
    void withdrawalReplacesDeletion() {
        Announcement a = service.publish(zoMember.getId(), false, request(zo.getId(), "Do wycofania", null));

        assertThatThrownBy(() -> service.withdraw(outsider.getId(), false, a.id()))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("ANNOUNCEMENT_NOT_ALLOWED"));

        service.withdraw(zoMember.getId(), false, a.id());

        assertThat(service.feed(10).items()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM announcements", Integer.class)).isEqualTo(1);
        assertThatThrownBy(() -> service.withdraw(zoMember.getId(), false, a.id()))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("ANNOUNCEMENT_ALREADY_WITHDRAWN"));
    }

    @Test
    void anotherMemberOfTheOrganOrAnAdminMayWithdraw() {
        TMember colleague = newMember("Ewa", "Kolezanka", "mazowieckie");
        grant(colleague, zo, "MEMBER");
        Announcement a = service.publish(zoMember.getId(), false, request(zo.getId(), "Pomyłka", null));
        Announcement b = service.publish(zoMember.getId(), false, request(zo.getId(), "Druga pomyłka", null));

        service.withdraw(colleague.getId(), false, a.id());
        service.withdraw(outsider.getId(), true, b.id());

        assertThat(service.feed(10).items()).isEmpty();
    }

    @Test
    void theTableIsAppendOnly() {
        Announcement a = service.publish(zoMember.getId(), false, request(zo.getId(), "Historia", null));

        assertThatThrownBy(() -> jdbc.update("DELETE FROM announcements WHERE id = ?", a.id()))
            .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("UPDATE announcements SET title = 'Zmiana' WHERE id = ?", a.id()))
            .isInstanceOf(DataAccessException.class).hasMessageContaining("append-only");
    }

    @Test
    void theAuditTrailCarriesIdsAndFieldNamesOnly() {
        service.publish(zoMember.getId(), false, request(zo.getId(), "Tytuł tajny", LocalDate.now().plusDays(3)));

        assertThat(auditCount("announcements :: publish")).isEqualTo(1);
        assertThat(auditPayloads("announcements :: publish"))
            .contains("title", "content", "linkUrl", "urgentUntil")
            .doesNotContain("Tytuł tajny", "Treść ogłoszenia", "example.org");
    }
}
