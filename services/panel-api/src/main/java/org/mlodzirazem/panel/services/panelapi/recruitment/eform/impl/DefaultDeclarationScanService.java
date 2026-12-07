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

package org.mlodzirazem.panel.services.panelapi.recruitment.eform.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailDispatch;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailMessage;
import org.mlodzirazem.panel.services.panelapi.mail.api.TransactionalMail;
import org.mlodzirazem.panel.services.panelapi.members.PermissionService;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMemberRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.DeclarationArtifactKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.DeclarationForm;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.DeclarationFormSessionStatus;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.DeclarationScanStatus;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.DeclarationSignatureType;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.RecruitmentCaseEventType;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.RecruitmentCaseStatus;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TDeclarationArtifact;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TDeclarationArtifactRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TDeclarationFormSession;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TDeclarationFormSessionRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TDeclarationScanSubmission;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TDeclarationScanSubmissionRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TRecruitmentCase;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TRecruitmentCaseEvent;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TRecruitmentCaseEventRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TRecruitmentCaseRepository;
import org.mlodzirazem.panel.services.panelapi.recruitment.DeclarationScanUploaded;
import org.mlodzirazem.panel.services.panelapi.recruitment.eform.DeclarationArtifactStore;
import org.mlodzirazem.panel.services.panelapi.recruitment.eform.DeclarationFormAccessException;
import org.mlodzirazem.panel.services.panelapi.recruitment.eform.DeclarationProperties;
import org.mlodzirazem.panel.services.panelapi.recruitment.eform.DeclarationScanService;
import org.mlodzirazem.panel.services.panelapi.recruitment.eform.RecruitmentEformRules;
import org.mlodzirazem.panel.services.panelapi.recruitment.eform.RecruitmentEformService;
import org.mlodzirazem.panel.services.panelapi.recruitment.workflow.RecruitmentWorkflowService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
class DefaultDeclarationScanService implements DeclarationScanService {
    static final int MAX_REJECTION_REASON = 500;

    private static final String CODE_TOKEN_INVALID = "TOKEN_INVALID";
    private static final String CODE_TOKEN_EXPIRED = "TOKEN_EXPIRED";
    private static final String CODE_CASE_CLOSED = "CASE_CLOSED";

    private static final String REJECTION_MAIL_PURPOSE = "recruitment-declaration-scan-rejected";
    private static final String REJECTION_MAIL_SUBJECT = "Młodzi Razem — prosimy o poprawkę deklaracji";
    private static final ZoneId MAIL_ZONE = ZoneId.of("Europe/Warsaw");
    private static final DateTimeFormatter MAIL_EXPIRY_FORMAT =
        DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Locale.forLanguageTag("pl-PL"));

    private final TRecruitmentCaseRepository cases;
    private final TDeclarationFormSessionRepository sessions;
    private final TDeclarationArtifactRepository artifacts;
    private final TDeclarationScanSubmissionRepository submissions;
    private final TRecruitmentCaseEventRepository caseEvents;
    private final TMemberRepository members;
    private final PermissionService permissions;
    private final RecruitmentWorkflowService workflow;
    private final DeclarationArtifactStore artifactStore;
    private final DeclarationProperties properties;
    private final TransactionalMail transactionalMail;
    private final AuditLog auditLog;
    private final ApplicationEventPublisher publisher;
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    @Override
    @Transactional
    public RecruitmentEformService.DeclarationForm upload(String token, byte[] content) {
        TDeclarationFormSession session = sessions
            .findCaseByTokenHashForUpdate(RecruitmentEformRules.sha256Hex(token))
            .orElseThrow(DefaultDeclarationScanService::tokenInvalid);
        TRecruitmentCase candidateCase = session.getRecruitmentCase();

        requireLive(session, candidateCase);

        if (session.getStatus() == DeclarationFormSessionStatus.SIGNED) {
            throw new ConflictException("DECLARATION_ALREADY_SIGNED",
                "The declaration of this form has already been signed");
        }

        if (session.getStatus() != DeclarationFormSessionStatus.FILLED) {
            throw new ConflictException("FORM_NOT_FILLED",
                "The candidate fills the form before handing in the declaration");
        }

        if (candidateCase.getStatus() != RecruitmentCaseStatus.AWAITING_DECLARATION) {
            throw new ConflictException("NOT_AWAITING_DECLARATION",
                "The declaration is handed in for a case awaiting it");
        }

        if (submissions.findFirstByRecruitmentCaseIdAndStatus(candidateCase.getId(), DeclarationScanStatus.PENDING)
            .isPresent()) {
            throw new ConflictException("SCAN_ALREADY_PENDING",
                "A handed-in declaration is waiting for the review of the okręg board");
        }

        if (content.length > properties.getMaxUploadMb() * 1024 * 1024) {
            throw new RuleViolationException("FILE_TOO_LARGE", "The document exceeds the accepted size");
        }

        String mediaType = RecruitmentEformRules.scanMediaType(content)
            .orElseThrow(() -> new RuleViolationException("FILE_INVALID",
                "The document must be a PDF, JPEG or PNG file"));

        TDeclarationArtifact artifact = new TDeclarationArtifact();
        artifact.setRecruitmentCase(candidateCase);
        artifact.setSession(session);
        artifact.setArtifactKind(DeclarationArtifactKind.SCAN);
        artifact.setContentSha256(RecruitmentEformRules.sha256Hex(content));
        artifact.setStorageRef(artifactStore.save(content));
        artifact.setDocumentSha256(templateSha(session));
        artifact.setTemplateVersion(RecruitmentEformRules.TEMPLATE_VERSION);
        artifact.setSignatureType(DeclarationSignatureType.SCAN);
        artifact.setSignerName(signerName(candidateCase));
        artifact.setValidatedAt(ZonedDateTime.now(clock));
        artifact.setValidationResult(checksOnly("CANDIDATE_UPLOAD"));
        artifacts.saveAndFlush(artifact);

        TDeclarationScanSubmission submission = new TDeclarationScanSubmission();
        submission.setRecruitmentCase(candidateCase);
        submission.setSession(session);
        submission.setArtifact(artifact);
        submission.setMediaType(mediaType);
        submission.setStatus(DeclarationScanStatus.PENDING);
        submissions.saveAndFlush(submission);

        List<String> fields = List.of("storage_ref", "content_sha256", "media_type");

        emit(candidateCase, null, RecruitmentCaseEventType.DECLARATION_SCAN_UPLOADED, fields);

        auditLog.record("recruitment :: declaration-scan-upload",
            AuditPayload.of("caseId", candidateCase.getId())
                .withId("submissionId", submission.getId())
                .withFields(fields)
                .withOutcome(DeclarationScanStatus.PENDING.name()));

        publisher.publishEvent(new DeclarationScanUploaded(candidateCase.getId(),
            candidateCase.getDistrict().getId(), submission.getId()));

        return new RecruitmentEformService.DeclarationForm(session.getStatus().name(), session.getExpiresAt(),
            null, RecruitmentEformRules.PDF_PATH_PREFIX + token + "/pdf", DeclarationScanStatus.PENDING.name());
    }

    @Override
    @Transactional(readOnly = true)
    public ScanFile file(long caseId, long submissionId, long actorMemberId) {
        TRecruitmentCase candidateCase = cases.findById(caseId)
            .orElseThrow(() -> new NotFoundException("recruitment case", caseId));

        requireCaseManage(actorMemberId, candidateCase);

        TDeclarationScanSubmission submission = submissions.findByIdAndRecruitmentCaseId(submissionId, caseId)
            .orElseThrow(() -> new NotFoundException("declaration scan", submissionId));
        String storageRef = submission.getArtifact().getStorageRef();

        if (storageRef == null) {
            throw new ConflictException("ARTIFACT_PURGED", "The declaration file was removed by the retention job");
        }

        return new ScanFile(artifactStore.load(storageRef), submission.getMediaType());
    }

    @Override
    @Transactional
    public void accept(long caseId, long submissionId, long actorMemberId) {
        TRecruitmentCase candidateCase = lockedOpenCase(caseId);

        requireCaseManage(actorMemberId, candidateCase);
        requireAwaiting(candidateCase);

        TDeclarationScanSubmission submission = pendingSubmission(submissionId, caseId);
        ZonedDateTime now = ZonedDateTime.now(clock);

        submission.setStatus(DeclarationScanStatus.ACCEPTED);
        submission.setDecidedAt(now);
        submission.setDecidedBy(members.getReferenceById(actorMemberId));
        submissions.saveAndFlush(submission);

        TDeclarationFormSession session = submission.getSession();

        expireOtherLiveSessions(caseId, session.getId());
        session.setStatus(DeclarationFormSessionStatus.SIGNED);
        session.setSignedAt(now);
        sessions.saveAndFlush(session);

        LocalDate receivedOn = submission.getCreatedAt() == null
            ? LocalDate.now(clock) : submission.getCreatedAt().withZoneSameInstant(clock.getZone()).toLocalDate();

        workflow.recordDeclaration(caseId, actorMemberId, DeclarationForm.SCAN,
            candidateCase.getAssessmentTrack(), receivedOn);

        List<String> fields = List.of("scan_submission_status");

        emit(candidateCase, actorMemberId, RecruitmentCaseEventType.DECLARATION_SCAN_ACCEPTED, fields);

        auditLog.record("recruitment :: declaration-scan-accept",
            AuditPayload.of("caseId", caseId)
                .withId("submissionId", submissionId)
                .withId("actorId", actorMemberId)
                .withFields(fields)
                .withOutcome(DeclarationScanStatus.ACCEPTED.name()));
    }

    @Override
    @Transactional
    public ScanRejection reject(long caseId, long submissionId, long actorMemberId, String reason) {
        TRecruitmentCase candidateCase = lockedOpenCase(caseId);

        requireCaseManage(actorMemberId, candidateCase);
        requireAwaiting(candidateCase);

        String trimmed = reason == null ? "" : reason.strip();

        if (trimmed.isEmpty() || trimmed.length() > MAX_REJECTION_REASON) {
            throw new RuleViolationException("REJECTION_REQUIRES_REASON",
                "A rejection needs a reason of 1-%d characters".formatted(MAX_REJECTION_REASON));
        }

        TDeclarationScanSubmission submission = pendingSubmission(submissionId, caseId);
        ZonedDateTime now = ZonedDateTime.now(clock);

        submission.setStatus(DeclarationScanStatus.REJECTED);
        submission.setDecidedAt(now);
        submission.setDecidedBy(members.getReferenceById(actorMemberId));
        submission.setRejectionReason(trimmed);
        submissions.saveAndFlush(submission);

        TDeclarationFormSession session = submission.getSession();

        expireOtherLiveSessions(caseId, session.getId());

        byte[] rawToken = new byte[RecruitmentEformRules.TOKEN_BYTES];
        secureRandom.nextBytes(rawToken);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(rawToken);
        ZonedDateTime expiresAt = now.plusHours(RecruitmentEformRules.LINK_TTL_HOURS);

        session.setTokenHash(RecruitmentEformRules.sha256Hex(token));
        session.setStatus(DeclarationFormSessionStatus.FILLED);
        session.setSignedAt(null);
        session.setExpiresAt(expiresAt);

        if (session.getFilledAt() == null) {
            session.setFilledAt(now);
        }

        sessions.saveAndFlush(session);

        List<String> fields = List.of("scan_submission_status", "rejection_reason", "token_hash", "expires_at");

        emit(candidateCase, actorMemberId, RecruitmentCaseEventType.DECLARATION_SCAN_REJECTED, fields);

        String dispatch = mailRejection(candidateCase, trimmed, properties.formUrl(token), expiresAt);

        auditLog.record("recruitment :: declaration-scan-reject",
            AuditPayload.of("caseId", caseId)
                .withId("submissionId", submissionId)
                .withId("actorId", actorMemberId)
                .withFields(fields)
                .withOutcome(DeclarationScanStatus.REJECTED.name() + "/" + dispatch));

        return new ScanRejection(dispatch);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PendingScan> pending(long caseId) {
        return submissions.findFirstByRecruitmentCaseIdAndStatus(caseId, DeclarationScanStatus.PENDING)
            .filter(submission -> submission.getRecruitmentCase().getStatus()
                == RecruitmentCaseStatus.AWAITING_DECLARATION)
            .map(submission -> new PendingScan(submission.getId(), submission.getMediaType(),
                submission.getCreatedAt()));
    }

    @Override
    @Transactional(readOnly = true)
    public Set<Long> casesWithPending(Collection<Long> caseIds) {
        if (caseIds.isEmpty()) {
            return Set.of();
        }

        return Set.copyOf(submissions.findCaseIdsWithStatus(caseIds, DeclarationScanStatus.PENDING,
            RecruitmentCaseStatus.AWAITING_DECLARATION));
    }

    private String mailRejection(TRecruitmentCase candidateCase, String reason, String formUrl,
                                 ZonedDateTime expiresAt) {
        String email = candidateCase.getCandidateEmail();

        if (email == null || email.isBlank()) {
            return RecruitmentEformService.DeclarationLink.NO_EMAIL;
        }

        String replyTo = candidateCase.getDistrict().getEmail();

        if (replyTo != null && replyTo.isBlank()) {
            replyTo = null;
        }

        MailDispatch dispatch = transactionalMail.sendAfterCommit(new MailMessage(email, REJECTION_MAIL_SUBJECT,
            rejectionMailBody(reason, formUrl, expiresAt, replyTo != null), REJECTION_MAIL_PURPOSE,
            "recruitment-case:" + candidateCase.getId(), replyTo));

        return dispatch.name();
    }

    static String rejectionMailBody(String reason, String formUrl, ZonedDateTime expiresAt, boolean canReply) {
        String contact = canReply
            ? "Masz pytania? Odpowiedz na tę wiadomość — trafi do zarządu Twojego okręgu."
            : "Ta wiadomość została wysłana automatycznie — nie odpowiadaj na nią. "
                + "W sprawie rekrutacji skontaktuj się z zarządem swojego okręgu.";

        return """
            Dzień dobry,

            zarząd okręgu sprawdził deklarację członkowską, którą wgrałeś lub wgrałaś, i prosi o jej poprawienie.

            Powód:
            %s

            Pobierz deklarację, podpisz ją ponownie i wgraj pod tym adresem:

            %s

            Link jest ważny do %s (czas polski). Jest przeznaczony wyłącznie dla Ciebie — nie przekazuj go \
            nikomu. Poprzedni link przestał działać.

            %s

            Młodzi Razem
            """.formatted(reason, formUrl,
            MAIL_EXPIRY_FORMAT.format(expiresAt.withZoneSameInstant(MAIL_ZONE)), contact);
    }

    private TRecruitmentCase lockedOpenCase(long caseId) {
        TRecruitmentCase candidateCase = cases.findByIdForUpdate(caseId)
            .orElseThrow(() -> new NotFoundException("recruitment case", caseId));

        if (candidateCase.getClosedAt() != null) {
            throw new ConflictException("CASE_NOT_OPEN", "A closed recruitment case is read-only");
        }

        return candidateCase;
    }

    private static void requireAwaiting(TRecruitmentCase candidateCase) {
        if (candidateCase.getStatus() != RecruitmentCaseStatus.AWAITING_DECLARATION) {
            throw new ConflictException("NOT_AWAITING_DECLARATION",
                "The handed-in declaration is reviewed in a case awaiting the declaration, not in %s"
                    .formatted(candidateCase.getStatus()));
        }
    }

    private TDeclarationScanSubmission pendingSubmission(long submissionId, long caseId) {
        TDeclarationScanSubmission submission = submissions.findByIdAndCaseForUpdate(submissionId, caseId)
            .orElseThrow(() -> new NotFoundException("declaration scan", submissionId));

        if (submission.getStatus() != DeclarationScanStatus.PENDING) {
            throw new ConflictException("SCAN_ALREADY_DECIDED", "The handed-in declaration is already reviewed");
        }

        return submission;
    }

    private void expireOtherLiveSessions(long caseId, long keepSessionId) {
        sessions.findAllByRecruitmentCaseId(caseId)
            .stream()
            .filter(other -> other.getId() != keepSessionId)
            .filter(other -> other.getStatus() == DeclarationFormSessionStatus.CREATED
                || other.getStatus() == DeclarationFormSessionStatus.FILLED)
            .forEach(other -> {
                other.setStatus(DeclarationFormSessionStatus.EXPIRED);
                sessions.saveAndFlush(other);
            });
    }

    private void requireLive(TDeclarationFormSession session, TRecruitmentCase candidateCase) {
        if (session.getStatus() == DeclarationFormSessionStatus.EXPIRED
            || session.getExpiresAt().isBefore(ZonedDateTime.now(clock))) {
            throw new DeclarationFormAccessException(CODE_TOKEN_EXPIRED,
                "The declaration form link has expired — the okręg board can issue a new one");
        }

        if (candidateCase.getClosedAt() != null) {
            throw new DeclarationFormAccessException(CODE_CASE_CLOSED,
                "The recruitment case is already closed");
        }
    }

    private void requireCaseManage(long actorMemberId, TRecruitmentCase candidateCase) {
        if (permissions.districtsWith(actorMemberId, PermissionType.RECRUITMENT_MANAGE)
            .contains(candidateCase.getDistrict().getId())
            || permissions.of(actorMemberId).canGlobally(PermissionType.RECRUITMENT_APPROVE)) {
            return;
        }

        throw new ForbiddenException("RECRUITMENT_MANAGE_REQUIRED",
            "Reviewing a handed-in declaration requires RECRUITMENT_MANAGE for the case's district"
                + " or a global RECRUITMENT_APPROVE");
    }

    private @Nullable String templateSha(TDeclarationFormSession session) {
        return artifacts.findAllBySessionId(session.getId())
            .stream()
            .filter(artifact -> artifact.getArtifactKind() == DeclarationArtifactKind.TEMPLATE_PDF)
            .reduce((older, newer) -> newer)
            .map(TDeclarationArtifact::getContentSha256)
            .orElse(null);
    }

    private static String signerName(TRecruitmentCase candidateCase) {
        String first = candidateCase.getCandidateFormalFirstName() == null
            ? "" : candidateCase.getCandidateFormalFirstName();
        String last = candidateCase.getCandidateFormalLastName() == null
            ? "" : candidateCase.getCandidateFormalLastName();
        String name = (first + " " + last).strip();

        return name.isEmpty() ? "candidate" : name;
    }

    private void emit(
        TRecruitmentCase candidateCase,
        @Nullable Long actorMemberId,
        RecruitmentCaseEventType type,
        List<String> fields
    ) {
        ObjectNode node = jsonMapper.createObjectNode();
        ArrayNode array = node.putArray("fields");
        fields.forEach(array::add);

        TRecruitmentCaseEvent event = new TRecruitmentCaseEvent();
        event.setRecruitmentCase(candidateCase);
        event.setEventType(type);
        event.setPayload(jsonMapper.writeValueAsString(node));

        if (actorMemberId != null) {
            TMember actor = members.getReferenceById(actorMemberId);
            event.setCreatedBy(actor);
        }

        caseEvents.saveAndFlush(event);
    }

    private String checksOnly(String check) {
        ObjectNode node = jsonMapper.createObjectNode();
        node.putArray("checks").add(check);
        node.putArray("failed");

        return jsonMapper.writeValueAsString(node);
    }

    private static DeclarationFormAccessException tokenInvalid() {
        return new DeclarationFormAccessException(CODE_TOKEN_INVALID, "The declaration form link is not valid");
    }
}
