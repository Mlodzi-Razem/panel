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

package org.mlodzirazem.panel.services.panelapi.notifications.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mlodzirazem.panel.services.panelapi.announcements.AnnouncementPublished;
import org.mlodzirazem.panel.services.panelapi.bodies.BodyMembershipChanged;
import org.mlodzirazem.panel.services.panelapi.community.CommunityMention;
import org.mlodzirazem.panel.services.panelapi.notifications.Audience;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationKind;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationPublisher;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationRequest;
import org.mlodzirazem.panel.services.panelapi.notifications.OrganPost;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Listeners of the events of other modules. They only read the event and publish a notification; they run in the
 * transaction of the change, so the notification commits (or rolls back) with it, and a failure here is logged and
 * never fails the change. Recruitment and the deadlines are published from the recruitment module itself.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class NotificationSources {
    private final NotificationPublisher notifications;
    private final JdbcClient jdbc;

    /** The holder is told about the own mandate (mandatory category); the rest of the organ about the changed composition. */
    @EventListener
    void onMandateChanged(BodyMembershipChanged event) {
        try {
            String organ = organName(event.bodyId());

            NotificationKind own = switch (event.change()) {
                case CREATED -> NotificationKind.MANDATE_GRANTED;
                case ENDED -> NotificationKind.MANDATE_ENDED;
                case VOIDED -> NotificationKind.MANDATE_VOIDED;
            };

            notifications.publish(new NotificationRequest(own, new Audience.OfMember(event.memberId()), event.bodyId(),
                Map.of("organ", organ)));
            notifications.publish(new NotificationRequest(NotificationKind.ORGAN_COMPOSITION_CHANGED,
                new Audience.BodyMembers(event.bodyId(), Set.of(event.memberId())), event.bodyId(),
                Map.of("organ", organ)));
            notifications.postToOrganSpace(OrganPost.ofBody(NotificationKind.ORGAN_COMPOSITION_CHANGED, event.bodyId(),
                event.bodyId(), Map.of("organ", organ)));
        } catch (RuntimeException e) {
            log.warn("mandate notification for organ {} failed: {}", event.bodyId(), e.getClass().getSimpleName());
        }
    }

    @EventListener
    void onAnnouncementPublished(AnnouncementPublished event) {
        try {
            notifications.publish(new NotificationRequest(NotificationKind.ANNOUNCEMENT_PUBLISHED,
                new Audience.AllMembers(), event.announcementId(), Map.of("organ", organName(event.bodyId()))));
        } catch (RuntimeException e) {
            log.warn("announcement notification {} failed: {}", event.announcementId(), e.getClass().getSimpleName());
        }
    }

    /** A reply in the Panel that mentions {@code @handle}: the mentioned members (not the author) are told. */
    @EventListener
    void onMention(CommunityMention event) {
        try {
            List<Long> mentioned = jdbc.sql("SELECT id FROM members WHERE status::text <> 'REMOVED' AND id <> :author"
                    + " AND domain_email IS NOT NULL AND lower(split_part(domain_email, '@', 1)) IN (:handles) ORDER BY id")
                .param("author", event.authorMemberId()).param("handles", List.copyOf(event.handles()))
                .query(Long.class).list();
            long thread = Math.abs((long) event.threadId().hashCode());

            for (long member : mentioned) {
                notifications.publish(new NotificationRequest(NotificationKind.MENTION, new Audience.OfMember(member),
                    thread, Map.of()));
            }
        } catch (RuntimeException e) {
            log.warn("mention notification failed: {}", e.getClass().getSimpleName());
        }
    }

    private String organName(long bodyId) {
        return jdbc.sql("SELECT name FROM bodies WHERE id = :id").param("id", bodyId).query(String.class).optional()
            .map(name -> name.replaceAll("[<>@\\p{Cntrl}]", " ").strip())
            .map(name -> name.length() > 120 ? name.substring(0, 120) : name)
            .filter(name -> !name.isEmpty())
            .orElse("organ");
    }
}
