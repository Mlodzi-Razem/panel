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
import org.mlodzirazem.panel.services.panelapi.bodies.FunctionWarning;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.elections.ApproveResult;
import org.mlodzirazem.panel.services.panelapi.elections.Candidacy;
import org.mlodzirazem.panel.services.panelapi.elections.Election;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionBeleniosService;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionEvent;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionKind;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionPlanning;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionProtocolService;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionQuestion;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionResult;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionResultService;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionSchedule;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionService;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionState;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionTransition;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionTrustee;
import org.mlodzirazem.panel.services.panelapi.elections.MandateParity;
import org.mlodzirazem.panel.services.panelapi.elections.NewCandidacy;
import org.mlodzirazem.panel.services.panelapi.elections.NewElection;
import org.mlodzirazem.panel.services.panelapi.elections.ParityGroup;
import org.mlodzirazem.panel.services.panelapi.elections.ParityOverview;
import org.mlodzirazem.panel.services.panelapi.elections.ResolveTie;
import org.mlodzirazem.panel.services.panelapi.elections.ResultStatus;
import org.mlodzirazem.panel.services.panelapi.elections.RollPreview;
import org.mlodzirazem.panel.services.panelapi.elections.RollSummary;
import org.mlodzirazem.panel.services.panelapi.elections.ScheduleChange;
import org.mlodzirazem.panel.services.panelapi.elections.SetParameters;
import org.mlodzirazem.panel.services.panelapi.elections.TieRule;
import org.mlodzirazem.panel.services.panelapi.elections.UpdateElection;
import org.mlodzirazem.panel.services.panelapi.elections.VerificationDecision;
import org.mlodzirazem.panel.services.panelapi.elections.VerifyCandidacy;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@RestController
@RequiredArgsConstructor
@Transactional
public class ElectionsController {
    private final CallerResolver callers;
    private final ElectionService elections;
    private final ElectionResultService results;
    private final ElectionBeleniosService belenios;
    private final ElectionProtocolService protocols;
    private final java.time.Clock clock;
    private final org.mlodzirazem.panel.services.panelapi.elections.KkwWorkflow workflow;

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
        @Nullable String decisionReference,
        boolean clearDistrict
    ) {
    }

    public record ScheduleRequest(
        @Nullable Instant nominationsOpenAt,
        @Nullable Instant nominationsCloseAt,
        @Nullable Instant verificationDeadlineAt,
        @Nullable Instant votingOpenAt,
        @Nullable Instant votingCloseAt,
        @Nullable Instant resultsAnnouncementAt,
        @Nullable Instant campaignEndAt,
        @Nullable String reason,
        @Nullable String decisionReference,
        @Nullable Boolean nominationsOnAnnouncement
    ) {
    }

    public record TrusteesRequest(@Nullable List<Long> memberIds) {
    }

    public record TransitionRequest(
        @Nullable ElectionState target,
        @Nullable String reason,
        @Nullable String decisionReference
    ) {
    }

    public record CandidacyRequest(
        @Nullable Long questionId,
        @Nullable Long candidateMemberId,
        @Nullable ParityGroup parityGroup
    ) {
    }

    public record ParametersRequest(
        @Nullable Long targetBodyId,
        @Nullable Integer seatsToFill,
        @Nullable Integer seatsFull,
        @Nullable LocalDate rollDate,
        @Nullable Boolean blankVote,
        @Nullable TieRule tieRule,
        @Nullable Integer minTurnoutPercent,
        @Nullable String reason,
        @Nullable String decisionReference
    ) {
    }

    public record RollRequest(@Nullable String decisionReference) {
    }

    public record ParityDeclarationRequest(
        @Nullable Long membershipId,
        @Nullable ParityGroup group,
        @Nullable String decisionReference,
        @Nullable String reason
    ) {
    }

    public record TieResolutionRequest(
        @Nullable List<Long> orderedCandidacyIds,
        @Nullable String decisionReference,
        @Nullable String reason
    ) {
    }

    public record ApprovalRequest(
        @Nullable String decisionReference,
        @Nullable LocalDate termStart,
        @Nullable List<FunctionWarning.Code> confirmedWarnings
    ) {
    }

    public record VerificationRequest(
        @Nullable VerificationDecision decision,
        @Nullable String decisionReference,
        @Nullable String reason
    ) {
    }

    public record Access(boolean canRead, boolean canManage, boolean commission, boolean participant) {
    }

    public record ElectionDetail(
        Election election,
        List<ElectionQuestion> questions,
        List<ElectionTrustee> trustees,
        Access access,
        @Nullable RollSummary roll,
        ElectionPlanning.Timeline timeline,
        List<String> setupSteps,
        @Nullable String votingUrl
    ) {
    }

    @GetMapping("/elections")
    public List<Election> list() {
        Caller caller = callers.require();

        return elections.list().stream().filter(e -> canRead(caller, e) || voterCanRead(caller, e)).toList();
    }

    @PostMapping("/elections")
    @ResponseStatus(HttpStatus.CREATED)
    public Election create(@RequestBody CreateElectionRequest request) {
        Caller caller = callers.require();

        if (request.kind() == null) {
            throw ApiException.badRequest("KIND_REQUIRED", "The kind of the election is required", List.of("kind"));
        }

        long commission = workflow.commissionId();
        if (request.kkwBodyId() != null && request.kkwBodyId() != commission)
            throw new ForbiddenException("Nieprawidłowa komisja wyborcza.");
        if (!workflow.canManageCommission(caller.id(), caller.permissions(), commission)) {
            throw new ForbiddenException("ELECTIONS_MANAGE is required for the commission of the election");
        }

        return elections.createDraft(new NewElection(
            nullToEmpty(request.title()),
            request.kind(),
            request.districtBodyId(),
            commission,
            nullToEmpty(request.decisionReference())
        ), caller.id());
    }

    @GetMapping("/elections/{id}")
    public ElectionDetail detail(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        Election election = voterReadable(caller, electionId);
        boolean commission = canRead(caller, election);

        List<ElectionTrustee> trustees = elections.trustees(electionId);
        boolean participant = trustees.stream().anyMatch(t -> t.memberId() == caller.id());

        return new ElectionDetail(election, elections.questions(electionId), trustees,
            new Access(true, canManage(caller, election), commission, participant),
            commission ? elections.roll(electionId) : null,
            ElectionPlanning.timeline(election.schedule(), election.state() == ElectionState.RESULT_PUBLISHED
                ? elections.events(electionId).stream().filter(e -> e.type().equals("RESULT_PUBLISHED")).map(org.mlodzirazem.panel.services.panelapi.elections.ElectionEvent::createdAt).findFirst().orElse(null) : null),
            commission ? belenios.setupStatus(electionId) : List.of(),
            belenios.votingUrl(election));
    }

    @PatchMapping("/elections/{id}")
    public Election update(@PathVariable("id") long electionId, @RequestBody UpdateElectionRequest request) {
        Caller caller = callers.require();
        manageable(caller, electionId);

        return elections.updateDraft(electionId,
            new UpdateElection(request.title(), request.districtBodyId(), request.decisionReference(), request.clearDistrict()), caller.id());
    }

    @PutMapping("/elections/{id}/schedule")
    public Election schedule(@PathVariable("id") long electionId, @RequestBody ScheduleRequest request) {
        Caller caller = callers.require();
        Election election = manageable(caller, electionId);
        ElectionSchedule schedule;
        if (request.nominationsOnAnnouncement() != null) {
            boolean onAnnouncement = request.nominationsOnAnnouncement();
            Instant open = onAnnouncement ? (election.state() == ElectionState.DRAFT ? null : election.schedule().nominationsOpenAt()) : request.nominationsOpenAt();
            schedule = ElectionSchedule.simplified(open, request.nominationsCloseAt(), request.campaignEndAt(), request.votingOpenAt(), request.votingCloseAt(), onAnnouncement);
            schedule.validateQuarterHours();
            if (!schedule.complete() || schedule.campaignEndAt() == null)
                throw ApiException.badRequest("SCHEDULE_INCOMPLETE", "Uzupełnij harmonogram", List.of("schedule"));
        } else {
            schedule = new ElectionSchedule(request.nominationsOpenAt(), request.nominationsCloseAt(),
                request.verificationDeadlineAt(), request.votingOpenAt(), request.votingCloseAt(),
                request.resultsAnnouncementAt(), request.campaignEndAt());
        }
        return elections.setSchedule(electionId,
            new ScheduleChange(schedule, request.reason(), request.decisionReference() == null ? election.decisionReference() : request.decisionReference()), caller.id());
    }

    @PutMapping("/elections/{id}/questions")
    public List<ElectionQuestion> questions(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        manageable(caller, electionId);

        throw new ConflictException("QUESTIONS_DERIVED", "The questions follow from the parameters of the election");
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
        Election election = voterReadable(caller, electionId);
        var all = elections.candidacies(electionId);
        return canRead(caller, election) ? all : all.stream().filter(c -> c.candidateMemberId() == caller.id()).toList();
    }

    @PostMapping("/elections/{id}/candidacies")
    @ResponseStatus(HttpStatus.CREATED)
    public Candidacy submit(@PathVariable("id") long electionId, @RequestBody CandidacyRequest request) {
        Caller caller = callers.require();

        if (request.questionId() == null || request.candidateMemberId() == null) {
            throw ApiException.badRequest("CANDIDACY_INCOMPLETE", "The question and the candidate are required",
                List.of("questionId", "candidateMemberId"));
        }

        if (request.candidateMemberId() != caller.id()) {
            throw new ForbiddenException("CANDIDACY_SELF_ONLY", "Only the candidate can submit the candidacy");
        }

        return workflow.submitNative(electionId, new NewCandidacy(request.questionId(),
            request.candidateMemberId(), request.parityGroup()), caller.id());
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

    @PutMapping("/elections/{id}/parameters")
    public Election parameters(@PathVariable("id") long electionId, @RequestBody ParametersRequest request) {
        Caller caller = callers.require();
        manageable(caller, electionId);

        return elections.setParameters(electionId, new SetParameters(request.targetBodyId(), request.seatsToFill(),
            request.seatsFull(), request.rollDate(), request.blankVote(), request.tieRule(),
            request.minTurnoutPercent(), request.reason(), request.decisionReference()), caller.id());
    }

    @GetMapping("/elections/{id}/roll/preview")
    public RollPreview rollPreview(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        readable(caller, electionId);

        return elections.rollPreview(electionId);
    }

    @PostMapping("/elections/{id}/roll")
    @ResponseStatus(HttpStatus.CREATED)
    public RollSummary freezeRoll(@PathVariable("id") long electionId, @RequestBody RollRequest request) {
        Caller caller = callers.require();
        manageable(caller, electionId);

        return elections.freezeRoll(electionId, request.decisionReference() == null ? "" : request.decisionReference(),
            caller.id());
    }

    @PostMapping("/elections/{id}/trustees/appointment")
    public List<ElectionTrustee> appointTrustees(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        manageable(caller, electionId);

        return elections.appointTrustees(electionId, caller.id());
    }

    @GetMapping("/elections/{id}/parity")
    public ParityOverview parity(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        readable(caller, electionId);

        return elections.parityOverview(electionId);
    }

    @GetMapping("/elections/parity-declarations")
    public List<MandateParity> parityDeclarations(@RequestParam("bodyId") long bodyId) {
        Caller caller = callers.require();

        if (!workflow.canReadCommission(caller.id(),caller.permissions(),workflow.commissionId())) {
            throw new ForbiddenException("ELECTIONS_READ is required");
        }

        return elections.mandateParities(bodyId);
    }

    @PostMapping("/elections/parity-declarations")
    @ResponseStatus(HttpStatus.CREATED)
    public MandateParity declareParity(@RequestBody ParityDeclarationRequest request) {
        Caller caller = callers.require();

        if (!workflow.canManageCommission(caller.id(),caller.permissions(),workflow.commissionId())) {
            throw new ForbiddenException("ELECTIONS_MANAGE is required");
        }

        if (request.membershipId() == null || request.group() == null) {
            throw ApiException.badRequest("PARITY_INCOMPLETE", "The mandate and the parity group are required",
                List.of("membershipId", "group"));
        }

        return elections.declareMandateParity(request.membershipId(), request.group(),
            request.decisionReference() == null ? "" : request.decisionReference(), request.reason(), caller.id());
    }

    @GetMapping("/elections/{id}/result")
    public @Nullable ElectionResult result(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        Election election = voterReadable(caller, electionId);
        return canRead(caller, election) || election.state() == ElectionState.RESULT_PUBLISHED ? results.result(electionId) : null;
    }

    @GetMapping(value = "/elections/{id}/protocol", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> protocol(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        Election election = voterReadable(caller, electionId);

        if (!canRead(caller, election)) {
            ElectionResult result = results.result(electionId);

            if (result == null || result.status() != ResultStatus.APPROVED) {
                throw new ConflictException("TALLY_NOT_READY", "The result of the election is not published yet");
            }
        }

        return ResponseEntity.ok()
                             .header(HttpHeaders.CONTENT_DISPOSITION,
                                 ContentDisposition.attachment().filename("protokol-wyborow-" + electionId + ".pdf")
                                                   .build().toString())
                             .contentType(MediaType.APPLICATION_PDF)
                             .body(protocols.protocol(electionId));
    }

    @PostMapping("/elections/{id}/result/tie-resolution")
    @ResponseStatus(HttpStatus.CREATED)
    public void resolveTie(@PathVariable("id") long electionId, @RequestBody TieResolutionRequest request) {
        Caller caller = callers.require();
        manageable(caller, electionId);

        results.resolveTie(electionId,
            new ResolveTie(request.orderedCandidacyIds(), request.decisionReference(), request.reason()), caller.id());
    }

    @PostMapping("/elections/{id}/result/approval")
    public ElectionResult approve(@PathVariable("id") long electionId, @RequestBody ApprovalRequest request) {
        Caller caller = callers.require();
        requireVotingEnded(manageable(caller, electionId));

        return results.approve(electionId, new ApproveResult(request.decisionReference(), request.termStart(),
            request.confirmedWarnings() == null ? Set.of() : new HashSet<>(request.confirmedWarnings())), caller.id());
    }

    @GetMapping("/elections/{id}/trustees/key-confirmations")
    public List<ElectionBeleniosService.KeyConfirmation> keyConfirmations(@PathVariable("id") long electionId) {
        readable(callers.require(), electionId);
        return belenios.keyConfirmations(electionId);
    }

    @PostMapping("/elections/{id}/trustees/key-confirmations")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public List<ElectionBeleniosService.KeyConfirmation> confirmKey(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        readable(caller, electionId);
        return belenios.confirmKey(electionId, caller.id());
    }

    @PostMapping("/elections/{id}/belenios/setup")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Election beleniosSetup(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        manageable(caller, electionId);

        return belenios.setup(electionId, caller.id());
    }

    @PostMapping("/elections/{id}/belenios/sync")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Election beleniosSync(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        manageable(caller, electionId);

        return belenios.sync(electionId, caller.id());
    }

    @PostMapping("/elections/{id}/belenios/tally")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Election beleniosTally(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        requireVotingEnded(manageable(caller, electionId));

        return belenios.requestTally(electionId, caller.id());
    }

    @PostMapping("/elections/{id}/belenios/result")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ElectionResult beleniosResult(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        requireVotingEnded(manageable(caller, electionId));

        return belenios.fetchResult(electionId, caller.id());
    }

    @GetMapping("/elections/{id}/belenios/participation")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ResponseEntity<ElectionBeleniosService.Participation> beleniosParticipation(
        @PathVariable("id") long electionId) {
        Caller caller = callers.require();
        Election election = elections.get(electionId);
        boolean commission = canRead(caller, election);
        boolean trustee = elections.trustees(electionId).stream().anyMatch(t -> t.memberId() == caller.id());

        if (!commission && !trustee) {
            throw new ForbiddenException("ELECTIONS_READ is required for this election");
        }

        return ResponseEntity.ok()
                             .cacheControl(CacheControl.noStore())
                             .body(belenios.participation(electionId, caller.id(), commission));
    }

    @GetMapping("/elections/{id}/belenios/turnout")
    public ElectionBeleniosService.Turnout beleniosTurnout(@PathVariable("id") long electionId) {
        Caller caller = callers.require();
        voterReadable(caller, electionId);

        return belenios.turnout(electionId);
    }

    private void requireVotingEnded(Election election) {
        Instant close=election.schedule().votingCloseAt();
        if(close==null || clock.instant().isBefore(close)) throw new org.mlodzirazem.panel.services.panelapi.core.error.ConflictException("ELECTION_VOTING_NOT_ENDED", "Nie upłynął termin głosowania.");
    }
    private Election readable(Caller caller, long electionId) {
        Election election = elections.get(electionId);

        if (!canRead(caller, election)) {
            throw new ForbiddenException("ELECTIONS_READ is required for this election");
        }

        return election;
    }

    private Election voterReadable(Caller caller, long electionId) {
        Election election = elections.get(electionId);

        if (!canRead(caller, election) && !voterCanRead(caller, election)) {
            throw new ForbiddenException("ELECTIONS_READ is required for this election");
        }

        return election;
    }

    private boolean voterCanRead(Caller caller, Election election) {
        return election.state() != ElectionState.DRAFT && election.state() != ElectionState.CANCELLED
            && elections.isVoter(election.id(), caller.id());
    }

    private Election manageable(Caller caller, long electionId) {
        Election election = elections.get(electionId);

        if (!canManage(caller, election)) {
            throw new ForbiddenException("ELECTIONS_MANAGE is required for this election");
        }

        return election;
    }

    private boolean canRead(Caller caller, Election election) {
        return workflow.canReadCommission(caller.id(), caller.permissions(), election.kkwBodyId());
    }

    private boolean canManage(Caller caller, Election election) {
        return workflow.canManageCommission(caller.id(), caller.permissions(), election.kkwBodyId());
    }

    private static String nullToEmpty(@Nullable String value) {
        return value == null ? "" : value;
    }
}
