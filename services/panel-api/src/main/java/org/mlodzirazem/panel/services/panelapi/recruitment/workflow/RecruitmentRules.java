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

package org.mlodzirazem.panel.services.panelapi.recruitment.workflow;

import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.RecruitmentAssessmentTrack;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.RecruitmentCaseStatus;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.RecruitmentRejectionReason;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

import static java.util.Map.entry;

public final class RecruitmentRules {
    public static final int STANDARD_ASSESSMENT_NOT_BEFORE_DAYS = 62;

    public static final int ASSESSMENT_NOT_LATER_DAYS = 76;

    public static final int AFFILIATED_ASSESSMENT_NOT_BEFORE_DAYS = 14;

    public static final int ENGAGED_ASSESSMENT_NOT_BEFORE_DAYS = 31;

    public static final int SECOND_ASSESSMENT_NOT_LATER_DAYS = 31;

    public static final int ADMISSION_RESOLUTION_NOT_LATER_DAYS = 7;

    public static final String TACIT_ZK_APPROVAL_NOTE = "termin minął bez opinii — art. 9 ust. 4 pkt 6";

    public static final Set<RecruitmentCaseStatus> POST_DECLARATION_STATES = Set.of(
        RecruitmentCaseStatus.DECLARATION_RECEIVED, RecruitmentCaseStatus.PROBATION,
        RecruitmentCaseStatus.PROBATION_EXTENDED, RecruitmentCaseStatus.ZO_RECOMMENDED,
        RecruitmentCaseStatus.ZK_VOTING, RecruitmentCaseStatus.ACCEPTED, RecruitmentCaseStatus.REJECTED
    );

    private static final Map<RecruitmentCaseStatus, Set<RecruitmentCaseStatus>> TRANSITIONS = Map.ofEntries(
        entry(RecruitmentCaseStatus.NEW, Set.of(
            RecruitmentCaseStatus.IN_PROGRESS, RecruitmentCaseStatus.NO_CONTACT, RecruitmentCaseStatus.REJECTED)),
        entry(RecruitmentCaseStatus.IN_PROGRESS, Set.of(
            RecruitmentCaseStatus.AWAITING_DECLARATION, RecruitmentCaseStatus.REJECTED,
            RecruitmentCaseStatus.NO_CONTACT)),
        entry(RecruitmentCaseStatus.NO_CONTACT, Set.of(
            RecruitmentCaseStatus.IN_PROGRESS, RecruitmentCaseStatus.REJECTED)),
        entry(RecruitmentCaseStatus.AWAITING_DECLARATION, Set.of(
            RecruitmentCaseStatus.DECLARATION_RECEIVED, RecruitmentCaseStatus.REJECTED)),
        entry(RecruitmentCaseStatus.DECLARATION_RECEIVED, Set.of(RecruitmentCaseStatus.PROBATION)),
        entry(RecruitmentCaseStatus.PROBATION, Set.of(
            RecruitmentCaseStatus.PROBATION_EXTENDED, RecruitmentCaseStatus.ZO_RECOMMENDED,
            RecruitmentCaseStatus.REJECTED)),
        entry(RecruitmentCaseStatus.PROBATION_EXTENDED, Set.of(
            RecruitmentCaseStatus.ZO_RECOMMENDED, RecruitmentCaseStatus.REJECTED)),
        entry(RecruitmentCaseStatus.ZO_RECOMMENDED, Set.of(RecruitmentCaseStatus.ZK_VOTING)),
        entry(RecruitmentCaseStatus.ZK_VOTING, Set.of(
            RecruitmentCaseStatus.ACCEPTED, RecruitmentCaseStatus.REJECTED)),
        entry(RecruitmentCaseStatus.ACCEPTED, Set.of()),
        entry(RecruitmentCaseStatus.REJECTED, Set.of())
    );

    private static final Map<RecruitmentCaseStatus, Set<RecruitmentRejectionReason>> REJECTION_REASONS = Map.ofEntries(
        entry(RecruitmentCaseStatus.NEW,
            Set.of(RecruitmentRejectionReason.FALSE_ENTRY, RecruitmentRejectionReason.OTHER)),
        entry(RecruitmentCaseStatus.IN_PROGRESS,
            Set.of(RecruitmentRejectionReason.NOT_FIT, RecruitmentRejectionReason.OTHER)),
        entry(RecruitmentCaseStatus.NO_CONTACT,
            Set.of(RecruitmentRejectionReason.NO_CONTACT, RecruitmentRejectionReason.OTHER)),
        entry(RecruitmentCaseStatus.AWAITING_DECLARATION,
            Set.of(RecruitmentRejectionReason.NO_DECLARATION, RecruitmentRejectionReason.FALSE_ENTRY,
                RecruitmentRejectionReason.OTHER)),
        entry(RecruitmentCaseStatus.DECLARATION_RECEIVED, Set.of()),
        entry(RecruitmentCaseStatus.PROBATION,
            Set.of(RecruitmentRejectionReason.NOT_FIT, RecruitmentRejectionReason.ZK_BAN,
                RecruitmentRejectionReason.OTHER)),
        entry(RecruitmentCaseStatus.PROBATION_EXTENDED,
            Set.of(RecruitmentRejectionReason.NOT_FIT, RecruitmentRejectionReason.ZK_BAN,
                RecruitmentRejectionReason.OTHER)),
        entry(RecruitmentCaseStatus.ZO_RECOMMENDED, Set.of()),
        entry(RecruitmentCaseStatus.ZK_VOTING,
            Set.of(RecruitmentRejectionReason.VOTE_FAILED, RecruitmentRejectionReason.ZK_BAN,
                RecruitmentRejectionReason.OTHER)),
        entry(RecruitmentCaseStatus.ACCEPTED, Set.of()),
        entry(RecruitmentCaseStatus.REJECTED, Set.of())
    );

    public static final int REJECTION_NOTE_MAX_LENGTH = 1000;

    private RecruitmentRules() {
    }

    public static boolean canTransition(RecruitmentCaseStatus from, RecruitmentCaseStatus to) {
        return TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }

    public static Set<RecruitmentCaseStatus> allowedTargets(RecruitmentCaseStatus from) {
        return TRANSITIONS.getOrDefault(from, Set.of());
    }

    public static @org.jspecify.annotations.Nullable String checkRejectionNote(
        RecruitmentRejectionReason reason, @org.jspecify.annotations.Nullable String note
    ) {
        String trimmed = note == null ? null : note.strip();
        String normalized = trimmed == null || trimmed.isEmpty() ? null : trimmed;

        if (reason == RecruitmentRejectionReason.OTHER && normalized == null) {
            throw new RuleViolationException("REJECTION_NOTE_REQUIRED",
                "The reason OTHER requires a note explaining it");
        }

        if (normalized != null && normalized.length() > REJECTION_NOTE_MAX_LENGTH) {
            throw new RuleViolationException("REJECTION_NOTE_TOO_LONG",
                "The note is longer than " + REJECTION_NOTE_MAX_LENGTH + " characters");
        }

        return normalized;
    }

    public static Set<RecruitmentRejectionReason> allowedRejectionReasons(RecruitmentCaseStatus from) {
        return REJECTION_REASONS.getOrDefault(from, Set.of());
    }

    public static LocalDate assessmentNotBeforeOn(LocalDate declarationReceivedOn, RecruitmentAssessmentTrack track) {
        int days = switch (track) {
            case STANDARD -> STANDARD_ASSESSMENT_NOT_BEFORE_DAYS;
            case AFFILIATED -> AFFILIATED_ASSESSMENT_NOT_BEFORE_DAYS;
            case ENGAGED -> ENGAGED_ASSESSMENT_NOT_BEFORE_DAYS;
        };

        return declarationReceivedOn.plusDays(days);
    }

    public static LocalDate assessmentNotLaterOn(LocalDate declarationReceivedOn) {
        return declarationReceivedOn.plusDays(ASSESSMENT_NOT_LATER_DAYS);
    }

    public static LocalDate secondAssessmentNotLaterOn(LocalDate extensionDecidedOn) {
        return extensionDecidedOn.plusDays(SECOND_ASSESSMENT_NOT_LATER_DAYS);
    }

    public static LocalDate admissionResolutionNotLaterOn(LocalDate zoRecommendedOn) {
        return zoRecommendedOn.plusDays(ADMISSION_RESOLUTION_NOT_LATER_DAYS);
    }

    public static void assertDecisionNotInFuture(LocalDate decidedOn, LocalDate today) {
        if (decidedOn.isAfter(today)) {
            throw new RuleViolationException("DECISION_DATE_IN_FUTURE",
                "The decision date cannot be in the future");
        }
    }

    public static void assertAssessmentNotTooEarly(LocalDate decidedOn, LocalDate assessmentNotBeforeOn) {
        if (decidedOn.isBefore(assessmentNotBeforeOn)) {
            throw new RuleViolationException("ASSESSMENT_TOO_EARLY",
                "The assessment cannot happen before %s (statute art. 9 ust. 4 pkt 4 or 9)".formatted(
                    assessmentNotBeforeOn));
        }
    }
}
