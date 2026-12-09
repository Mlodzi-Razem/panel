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
import org.mlodzirazem.panel.services.panelapi.community.CommunityMention;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@PostgresTest
class NotificationJobsTest extends DomainTestSupport {
    @Autowired
    NotificationCenter center;

    @Autowired
    ApplicationEventPublisher events;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    org.springframework.context.ApplicationContext context;

    @AfterEach
    void clean() {
        jdbc.execute("DELETE FROM notifications");
        jdbc.execute("DELETE FROM body_sync_status");
    }

    private Object job() {
        return context.getBean("notificationJobs");
    }

    private Object call(String method) throws Exception {
        var m = job().getClass().getDeclaredMethod(method);
        m.setAccessible(true);

        return m.invoke(job());
    }

    @Test
    void retentionDeletesOnlyWhatIsOlderThanThePeriod() throws Exception {
        TMember member = newMember("Ala", "Old", "mazowieckie");
        jdbc.update("INSERT INTO notifications (recipient_member_id, category, kind, object_type, template_key, link_path,"
            + " dedup_key, created_at) VALUES (?, 'FEES', 'FEE_ARREARS', 'member', 'fee.arrears.v1', '/fees', 'old', now() - interval '200 days')",
            member.getId());
        jdbc.update("INSERT INTO notifications (recipient_member_id, category, kind, object_type, template_key, link_path,"
            + " dedup_key, created_at) VALUES (?, 'FEES', 'FEE_ARREARS', 'member', 'fee.arrears.v1', '/fees', 'recent', now() - interval '10 days')",
            member.getId());

        assertThat(call("purgeOld")).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT dedup_key FROM notifications", String.class)).containsExactly("recent");
    }

    @Test
    void aSyncErrorOfAnOrganGoesToTheAdministratorsOncePerDay() throws Exception {
        TMember admin = newMember("Ada", "Admin", "mazowieckie");
        grant(admin, body("national-it-proxy"), "PROXY");
        TMember plain = newMember("Pla", "In", "mazowieckie");
        long boardId = board("mazowieckie").getId();
        jdbc.update("INSERT INTO body_sync_status (body_id, state, error_code) VALUES (?, 'ERROR', 'GROUP_MISSING')", boardId);

        assertThat(call("notifySyncErrors")).isEqualTo(1);
        assertThat(call("notifySyncErrors")).isEqualTo(0);

        NotificationView notification = center.list(admin.getId(), 0, 5, false).items().getFirst();
        assertThat(notification.kind()).isEqualTo(NotificationKind.SYNC_ERROR);
        assertThat(notification.title()).contains("(GROUP_MISSING)");
        assertThat(center.unreadCount(plain.getId())).isZero();
    }

    @Test
    void aMentionInAPanelReplyToldTheMentionedMemberAndNotTheAuthor() {
        TMember author = newMember("Aut", "Hor", "mazowieckie");
        TMember mentioned = newMember("Men", "Tioned", "slaskie");
        String handle = mentioned.getDomainEmail().substring(0, mentioned.getDomainEmail().indexOf('@'));
        String own = author.getDomainEmail().substring(0, author.getDomainEmail().indexOf('@'));

        tx.executeWithoutResult(s -> events.publishEvent(new CommunityMention(author.getId(), "spaces/X/threads/Y",
            Set.of(handle, own, "nobody.here"))));

        assertThat(center.list(mentioned.getId(), 0, 5, false).items()).extracting(NotificationView::kind)
            .containsExactly(NotificationKind.MENTION);
        assertThat(center.list(mentioned.getId(), 0, 5, false, NotificationCategory.MENTIONS).items())
            .extracting(NotificationView::kind).containsExactly(NotificationKind.MENTION);
        assertThat(center.list(mentioned.getId(), 0, 5, false, NotificationCategory.ELECTIONS).items()).isEmpty();
        assertThat(center.list(mentioned.getId(), 0, 5, false, NotificationCategory.ELECTIONS).totalItems()).isZero();
        assertThat(center.unreadCount(author.getId())).isZero();
    }
}
