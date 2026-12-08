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
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.elections.Candidacy;
import org.mlodzirazem.panel.services.panelapi.elections.Election;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionEvent;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionEventRecorded;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionEventType;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionService;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionState;
import org.mlodzirazem.panel.services.panelapi.notifications.Audience;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationKind;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationPublisher;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationRequest;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
class ElectionNotificationSources {
    private static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");
    private static final Duration NOMINATIONS_REMINDER = Duration.ofHours(48);
    private static final Duration VOTING_REMINDER = Duration.ofHours(24);

    private final ElectionService elections;
    private final NotificationPublisher notifications;
    private final Clock clock;

    @Async
    @TransactionalEventListener(fallbackExecution = true)
    void onElectionEvent(ElectionEventRecorded event) {
        try {
            handle(event);
        } catch (RuntimeException e) {
            log.warn("election notification {} for election {} failed: {}", event.type(), event.electionId(),
                e.getClass().getSimpleName());
        }
    }

    int handle(ElectionEventRecorded event) {
        Election election = elections.get(event.electionId());

        return switch (event.type()) {
            case NOMINATIONS_OPENED -> toElectorate(election, NotificationKind.ELECTION_NOMINATIONS_OPENED,
                election.schedule().nominationsCloseAt());
            case OPENED -> toElectorate(election, NotificationKind.ELECTION_VOTING_OPENED,
                election.schedule().votingCloseAt());
            case RESULT_PUBLISHED -> toElectorate(election, NotificationKind.ELECTION_RESULTS, null);
            case CANCELLED -> wasAnnounced(election) ? toElectorate(election, NotificationKind.ELECTION_CANCELLED, null) : 0;
            case CANDIDACY_SUBMITTED -> toCommission(election, event.ids().get("candidacyId"));
            case CANDIDACY_VERIFIED -> toCandidate(election, event.ids().get("candidacyId"));
            default -> 0;
        };
    }

    @Scheduled(cron = "0 0 * * * *", zone = "Europe/Warsaw")
    void remindersRun() {
        try {
            remind();
        } catch (RuntimeException e) {
            log.warn("election reminders failed: {}", e.getClass().getSimpleName());
        }
    }

    int remind() {
        Instant now = clock.instant();
        int created = 0;

        for (Election election : elections.list()) {
            try {
                if (election.state() == ElectionState.NOMINATIONS_OPEN
                    && closesWithin(election.schedule().nominationsCloseAt(), now, NOMINATIONS_REMINDER)) {
                    created += toElectorate(election, NotificationKind.ELECTION_NOMINATIONS_CLOSING,
                        election.schedule().nominationsCloseAt());
                } else if (election.state() == ElectionState.VOTING
                    && closesWithin(election.schedule().votingCloseAt(), now, VOTING_REMINDER)) {
                    created += toElectorate(election, NotificationKind.ELECTION_VOTING_CLOSING,
                        election.schedule().votingCloseAt());
                }
            } catch (RuntimeException e) {
                log.warn("election reminder for election {} failed: {}", election.id(), e.getClass().getSimpleName());
            }
        }

        return created;
    }

    private int toElectorate(Election election, NotificationKind kind, @Nullable Instant dueAt) {
        Map<String, String> params = new HashMap<>();
        params.put("election", title(election));

        if (kind.parameters().contains("dueDate")) {
            if (dueAt == null) {
                return 0;
            }

            params.put("dueDate", dueAt.atZone(WARSAW).toLocalDate().toString());
        }

        return notifications.publish(new NotificationRequest(kind,
            new Audience.Members(new HashSet<>(elections.electorate(election.id()))), election.id(), params, "election"));
    }

    private int toCommission(Election election, @Nullable Long candidacyId) {
        if (candidacyId == null) {
            return 0;
        }

        return notifications.publish(new NotificationRequest(NotificationKind.ELECTION_CANDIDACY_SUBMITTED,
            new Audience.BodyMembers(election.kkwBodyId()), election.id(), Map.of("election", title(election)),
            "candidacy-" + candidacyId));
    }

    private int toCandidate(Election election, @Nullable Long candidacyId) {
        if (candidacyId == null) {
            return 0;
        }

        return elections.candidacies(election.id()).stream()
                        .filter(candidacy -> candidacy.id() == candidacyId)
                        .findFirst()
                        .map(Candidacy::candidateMemberId)
                        .map(member -> notifications.publish(new NotificationRequest(
                            NotificationKind.ELECTION_CANDIDACY_DECIDED, new Audience.OfMember(member), election.id(),
                            Map.of("election", title(election)), "candidacy-" + candidacyId)))
                        .orElse(0);
    }

    private boolean wasAnnounced(Election election) {
        return elections.events(election.id()).stream()
                        .map(ElectionEvent::type)
                        .anyMatch(ElectionEventType.NOMINATIONS_OPENED.name()::equals);
    }

    private static boolean closesWithin(@Nullable Instant closesAt, Instant now, Duration window) {
        return closesAt != null && closesAt.isAfter(now) && !closesAt.isAfter(now.plus(window));
    }

    private static String title(Election election) {
        String title = election.title().replaceAll("[<>@\\p{Cntrl}]", " ").replaceAll("\\s+", " ").strip();

        if (title.length() > 120) {
            title = title.substring(0, 120).strip();
        }

        return title.isEmpty() ? "wybory" : title;
    }
}
