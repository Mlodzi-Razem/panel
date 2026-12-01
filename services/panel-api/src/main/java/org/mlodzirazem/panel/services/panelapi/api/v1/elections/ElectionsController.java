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
package org.mlodzirazem.panel.services.panelapi.api.v1.elections;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.ApiException;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.Caller;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.CallerResolver;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.elections.Candidacy;
import org.mlodzirazem.panel.services.panelapi.elections.Election;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionEvent;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionKind;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionQuestion;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionSchedule;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionService;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionState;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionTransition;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionTrustee;
import org.mlodzirazem.panel.services.panelapi.elections.NewCandidacy;
import org.mlodzirazem.panel.services.panelapi.elections.NewElection;
import org.mlodzirazem.panel.services.panelapi.elections.QuestionDraft;
import org.mlodzirazem.panel.services.panelapi.elections.ScheduleChange;
import org.mlodzirazem.panel.services.panelapi.elections.UpdateElection;
import org.mlodzirazem.panel.services.panelapi.elections.VerificationDecision;
import org.mlodzirazem.panel.services.panelapi.elections.VerifyCandidacy;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequiredArgsConstructor
@Transactional
public class ElectionsController {
    private final CallerResolver callers;
    private final ElectionService elections;

    public record CreateElectionRequest(
        @Nullable String title,
        @Nullable ElectionKind kind,
        @Nullable Long districtBodyId,
        @Nullable Long kkwBodyId,
        @Nullable String decisionReference
    ) {
    }

    public record UpdateElectionRequest(
        @Nullable String title,
        @Nullable Long districtBodyId,
        @Nullable String decisionReference
    ) {
    }

    public record ScheduleRequest(
        @Nullable Instant nominationsOpenAt,
        @Nullable Instant nominationsCloseAt,
        @Nullable Instant verificationDeadlineAt,
        @Nullable Instant votingOpenAt,
        @Nullable Instant votingCloseAt,
        @Nullable Instant resultsAnnouncementAt,
        @Nullable String reason,
        @Nullable String decisionReference
    ) {
    }

    public record QuestionRequest(
        @Nullable String title,
        @Nullable Long bodyId,
        @Nullable Long memberTypeId,
        @Nullable Integer seats,
        @Nullable Integer minChoices,
        @Nullable Integer maxChoices
    ) {
    }

    public record QuestionsRequest(@Nullable List<QuestionRequest> questions) {
    }

    public record TrusteesRequest(@Nullable List<Long> memberIds) {
    }

    public record TransitionRequest(
        @Nullable ElectionState target,
        @Nullable String reason,
        @Nullable String decisionReference
    ) {
    }

    public record CandidacyRequest(@Nullable Long questionId, @Nullable Long candidateMemberId) {
    }

    public record VerificationRequest(
        @Nullable VerificationDecision decision,
        @Nullable String decisionReference,
        @Nullable String reason
    ) {
    }

    public record Access(boolean canRead, boolean canManage) {
    }

    public record ElectionDetail(
        Election election,
        List<ElectionQuestion> questions,
        List<ElectionTrustee> trustees,
        Access access
    ) {
    }

    @GetMapping("/elections")
    public List<Election> list() {
        Caller caller = callers.require();

        return elections.list().stream().filter(e -> canRead(caller, e)).toList();
    }

    @PostMapping("/elections")
    @ResponseStatus(HttpStatus.CREATED)
    public Election create(@RequestBody CreateElectionRequest request) {
        Caller caller = callers.require();

        if (request.kind() == null) {
            throw ApiException.badRequest("KIND_REQUIRED", "The kind of the election is required", List.of("kind"));
        }

        if (request.kkwBodyId() == null) {
            throw ApiException.badRequest("KKW_BODY_REQUIRED", "The commission is required", List.of("kkwBodyId"));
        }

        if (!caller.permissions().canOnBody(PermissionType.ELECTIONS_MANAGE, request.kkwBodyId())) {
            throw new ForbiddenException("ELECTIONS_MANAGE is required for the commission of the election");
        }

        return elections.createDraft(new NewElection(
            nullToEmpty(request.title()),
            request.kind(),
            request.districtBodyId(),
            request.kkwBodyId(),
            nullToEmpty(request.decisionReference())
        ), caller.id());
    }

    @GetMapping("/elections/{id}")
    public ElectionDetail detail(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        Election election = readable(caller, electionId);

        return new ElectionDetail(election, elections.questions(electionId), elections.trustees(electionId),
            new Access(true, canManage(caller, election)));
    }

    @PatchMapping("/elections/{id}")
    public Election update(@PathVariable("id") long electionId, @RequestBody UpdateElectionRequest request) {
        Caller caller = callers.require();
        manageable(caller, electionId);

        return elections.updateDraft(electionId,
            new UpdateElection(request.title(), request.districtBodyId(), request.decisionReference()), caller.id());
    }

    @PutMapping("/elections/{id}/schedule")
    public Election schedule(@PathVariable("id") long electionId, @RequestBody ScheduleRequest request) {
        Caller caller = callers.require();
        manageable(caller, electionId);

        ElectionSchedule schedule = new ElectionSchedule(request.nominationsOpenAt(), request.nominationsCloseAt(),
            request.verificationDeadlineAt(), request.votingOpenAt(), request.votingCloseAt(),
            request.resultsAnnouncementAt());

        return elections.setSchedule(electionId,
            new ScheduleChange(schedule, request.reason(), request.decisionReference()), caller.id());
    }

    @PutMapping("/elections/{id}/questions")
    public List<ElectionQuestion> questions(@PathVariable("id") long electionId, @RequestBody QuestionsRequest request) {
        Caller caller = callers.require();
        manageable(caller, electionId);

        if (request.questions() == null) {
            throw ApiException.badRequest("QUESTIONS_REQUIRED", "The questions are required", List.of("questions"));
        }

        List<QuestionDraft> drafts = request.questions().stream().map(ElectionsController::draft).toList();

        return elections.setQuestions(electionId, drafts, caller.id());
    }

    @PutMapping("/elections/{id}/trustees")
    public List<ElectionTrustee> trustees(@PathVariable("id") long electionId, @RequestBody TrusteesRequest request) {
        Caller caller = callers.require();
        manageable(caller, electionId);

        if (request.memberIds() == null) {
            throw ApiException.badRequest("TRUSTEES_REQUIRED", "The trustees are required", List.of("memberIds"));
        }

        return elections.setTrustees(electionId, request.memberIds(), caller.id());
    }

    @PostMapping("/elections/{id}/transitions")
    public Election transition(@PathVariable("id") long electionId, @RequestBody TransitionRequest request) {
        Caller caller = callers.require();
        manageable(caller, electionId);

        if (request.target() == null) {
            throw ApiException.badRequest("TARGET_REQUIRED", "The target state is required", List.of("target"));
        }

        return elections.transition(electionId,
            new ElectionTransition(request.target(), request.reason(), request.decisionReference()), caller.id());
    }

    @GetMapping("/elections/{id}/candidacies")
    public List<Candidacy> candidacies(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        readable(caller, electionId);

        return elections.candidacies(electionId);
    }

    @PostMapping("/elections/{id}/candidacies")
    @ResponseStatus(HttpStatus.CREATED)
    public Candidacy submit(@PathVariable("id") long electionId, @RequestBody CandidacyRequest request) {
        Caller caller = callers.require();

        if (request.questionId() == null || request.candidateMemberId() == null) {
            throw ApiException.badRequest("CANDIDACY_INCOMPLETE", "The question and the candidate are required",
                List.of("questionId", "candidateMemberId"));
        }

        return elections.submitCandidacy(electionId, new NewCandidacy(request.questionId(),
            request.candidateMemberId()), caller.id());
    }

    @PostMapping("/elections/{id}/candidacies/{candidacyId}/consent")
    public Candidacy consent(@PathVariable("id") long electionId, @PathVariable("candidacyId") long candidacyId) {
        Caller caller = callers.require();

        return elections.recordConsent(electionId, candidacyId, caller.id());
    }

    @PostMapping("/elections/{id}/candidacies/{candidacyId}/verification")
    public Candidacy verify(
        @PathVariable("id") long electionId,
        @PathVariable("candidacyId") long candidacyId,
        @RequestBody VerificationRequest request
    ) {
        Caller caller = callers.require();
        manageable(caller, electionId);

        return elections.verifyCandidacy(electionId, candidacyId,
            new VerifyCandidacy(request.decision(), request.decisionReference(), request.reason()), caller.id());
    }

    @GetMapping("/elections/{id}/events")
    public List<ElectionEvent> events(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        readable(caller, electionId);

        return elections.events(electionId);
    }

    private Election readable(Caller caller, long electionId) {
        Election election = elections.get(electionId);

        if (!canRead(caller, election)) {
            throw new ForbiddenException("ELECTIONS_READ is required for this election");
        }

        return election;
    }

    private Election manageable(Caller caller, long electionId) {
        Election election = elections.get(electionId);

        if (!canManage(caller, election)) {
            throw new ForbiddenException("ELECTIONS_MANAGE is required for this election");
        }

        return election;
    }

    private static boolean canRead(Caller caller, Election election) {
        return caller.permissions().canOnBody(PermissionType.ELECTIONS_READ, election.kkwBodyId())
            || canManage(caller, election);
    }

    private static boolean canManage(Caller caller, Election election) {
        return caller.permissions().canOnBody(PermissionType.ELECTIONS_MANAGE, election.kkwBodyId());
    }

    private static QuestionDraft draft(QuestionRequest request) {
        int seats = request.seats() == null ? 0 : request.seats();
        int max = request.maxChoices() == null ? seats : request.maxChoices();

        return new QuestionDraft(nullToEmpty(request.title()), request.bodyId(), request.memberTypeId(), seats,
            request.minChoices() == null ? 0 : request.minChoices(), max);
    }

    private static String nullToEmpty(@Nullable String value) {
        return value == null ? "" : value;
    }
}
