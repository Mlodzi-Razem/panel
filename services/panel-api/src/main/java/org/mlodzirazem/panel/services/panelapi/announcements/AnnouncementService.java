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

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.core.error.InvalidInputException;
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembership;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembershipRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.community.TAnnouncement;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.community.TAnnouncementRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMemberRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Announcements of the organs (ZK, ZO, KR) shown on the start page. Everyone signed in reads them; a member
 * holding a current mandate in the organ publishes for it, and so does an admin (BODIES_MANAGE). Nothing is
 * edited or deleted: a mistaken or outdated announcement is withdrawn. The audit trail carries ids and field
 * names only.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class AnnouncementService {
    public static final Set<BodyKind> ORGAN_KINDS = EnumSet.of(
        BodyKind.NATIONAL_BOARD, BodyKind.DISTRICT_BOARD, BodyKind.NATIONAL_COUNCIL);
    public static final int MAX_FEED = 50;
    private static final int TITLE_MAX = 120;
    private static final int CONTENT_MAX = 2000;
    private static final int LINK_MAX = 500;

    private final TAnnouncementRepository announcements;
    private final TBodyRepository bodies;
    private final TBodyMembershipRepository memberships;
    private final TMemberRepository members;
    private final AuditLog auditLog;
    private final Clock clock;
    private final org.springframework.context.ApplicationEventPublisher events;

    /** Organs the member may publish for: the organs of their current mandates; every organ for an admin. */
    @Transactional(readOnly = true)
    public List<AnnouncementBody> publishableBodies(long memberId, boolean admin) {
        Map<Long, AnnouncementBody> result = new LinkedHashMap<>();

        if (admin) {
            for (BodyKind kind : ORGAN_KINDS) {
                bodies.findAllByKind(kind).forEach(b -> result.put(b.getId(), toBody(b)));
            }
        } else {
            for (TBodyMembership m : memberships.findActiveByMemberId(memberId, LocalDate.now(clock))) {
                BodyKind kind = m.getBody().kind();

                if (kind != null && ORGAN_KINDS.contains(kind)) {
                    result.putIfAbsent(m.getBody().getId(), toBody(m.getBody()));
                }
            }
        }

        return result.values().stream().sorted(Comparator.comparing(AnnouncementBody::name)).toList();
    }

    public Announcement publish(long memberId, boolean admin, NewAnnouncement request) {
        String title = request.title() == null ? "" : request.title().strip();
        String content = blankToNull(request.content());
        String link = blankToNull(request.linkUrl());

        if (title.isEmpty() || title.length() > TITLE_MAX) {
            throw new InvalidInputException("INVALID_VALUE", "The title is required (up to " + TITLE_MAX + " characters)");
        }
        if (content != null && content.length() > CONTENT_MAX) {
            throw new InvalidInputException("INVALID_VALUE", "The content is too long");
        }
        if (link != null && (link.length() > LINK_MAX || !link.matches("(?i)^https?://\\S+$"))) {
            throw new InvalidInputException("INVALID_VALUE", "The link must be an http(s) address");
        }

        LocalDate today = LocalDate.now(clock);

        if (request.urgentUntil() != null && request.urgentUntil().isBefore(today)) {
            throw new InvalidInputException("INVALID_VALUE", "The urgent-until date cannot be in the past");
        }

        TBody body = bodies.findById(request.bodyId()).orElseThrow(() -> new NotFoundException("Body", request.bodyId()));

        if (publishableBodies(memberId, admin).stream().noneMatch(b -> b.id() == body.getId())) {
            throw new ForbiddenException("ANNOUNCEMENT_NOT_ALLOWED", "Publishing needs a mandate in this organ");
        }

        TAnnouncement row = new TAnnouncement();
        row.setBodyId(body.getId());
        row.setTitle(title);
        row.setContent(content);
        row.setLinkUrl(link);
        row.setUrgentUntil(request.urgentUntil());
        row.setPublishedById(memberId);
        row.setPublishedAt(ZonedDateTime.now(clock).withZoneSameInstant(ZoneOffset.UTC));
        announcements.saveAndFlush(row);

        List<String> fields = new ArrayList<>(List.of("title"));
        if (content != null) {
            fields.add("content");
        }
        if (link != null) {
            fields.add("linkUrl");
        }
        if (row.getUrgentUntil() != null) {
            fields.add("urgentUntil");
        }
        auditLog.record("announcements :: publish",
            AuditPayload.of("announcementId", row.getId()).withId("bodyId", body.getId()).withFields(fields));

        events.publishEvent(new AnnouncementPublished(row.getId(), body.getId()));

        return view(row, body.getName(), today);
    }

    /** The author, a member with a current mandate in the same organ, or an admin withdraws; once only. */
    public void withdraw(long memberId, boolean admin, long announcementId) {
        TAnnouncement row = announcements.findById(announcementId)
            .orElseThrow(() -> new NotFoundException("Announcement", announcementId));

        boolean allowed = admin
            || row.getPublishedById() == memberId
            || publishableBodies(memberId, false).stream().anyMatch(b -> b.id() == row.getBodyId());

        if (!allowed) {
            throw new ForbiddenException("ANNOUNCEMENT_NOT_ALLOWED", "Only the author or the organ can withdraw it");
        }
        if (row.getWithdrawnAt() != null) {
            throw new ConflictException("ANNOUNCEMENT_ALREADY_WITHDRAWN", "The announcement is already withdrawn");
        }

        row.setWithdrawnById(memberId);
        row.setWithdrawnAt(ZonedDateTime.now(clock).withZoneSameInstant(ZoneOffset.UTC));
        announcements.saveAndFlush(row);
        auditLog.record("announcements :: withdraw",
            AuditPayload.of("announcementId", row.getId()).withId("bodyId", row.getBodyId()));
    }

    @Transactional(readOnly = true)
    public AnnouncementFeed feed(int limit) {
        LocalDate today = LocalDate.now(clock);
        List<TAnnouncement> rows = announcements.findLive(PageRequest.of(0, Math.max(1, Math.min(limit, MAX_FEED))));
        Map<Long, String> bodyNames = new HashMap<>();
        Map<Long, String> authors = new HashMap<>();
        List<Announcement> items = rows.stream().map(r -> view(r,
            bodyNames.computeIfAbsent(r.getBodyId(), id -> bodies.findById(id).map(TBody::getName).orElse("?")),
            authors, today)).toList();

        Announcement urgent = items.stream().filter(Announcement::urgent).findFirst().orElse(null);

        return new AnnouncementFeed(urgent, items);
    }

    private Announcement view(TAnnouncement r, String bodyName, LocalDate today) {
        return view(r, bodyName, new HashMap<>(), today);
    }

    private Announcement view(TAnnouncement r, String bodyName, Map<Long, String> authors, LocalDate today) {
        String author = authors.computeIfAbsent(r.getPublishedById(), id -> label(members.findById(id)));
        boolean urgent = r.getUrgentUntil() != null && !r.getUrgentUntil().isBefore(today);

        return new Announcement(r.getId(), r.getBodyId(), bodyName, r.getTitle(), r.getContent(), r.getLinkUrl(),
            r.getUrgentUntil(), author, r.getPublishedAt(), urgent);
    }

    static String label(Optional<TMember> member) {
        return member.map(m -> {
            String last = m.getPreferredNameLast();
            return m.getPreferredNameFirst() + (last == null || last.isBlank() ? "" : " " + last.strip().charAt(0) + ".");
        }).orElse("?");
    }

    private static AnnouncementBody toBody(TBody b) {
        return new AnnouncementBody(b.getId(), b.getName(), b.kind());
    }

    private static @Nullable String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
