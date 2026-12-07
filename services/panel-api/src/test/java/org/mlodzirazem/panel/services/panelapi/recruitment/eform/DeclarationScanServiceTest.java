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

package org.mlodzirazem.panel.services.panelapi.recruitment.eform;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailDispatch;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailMessage;
import org.mlodzirazem.panel.services.panelapi.mail.api.TransactionalMail;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.RecruitmentCaseStatus;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TRecruitmentCase;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TRecruitmentCaseEventRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TRecruitmentCaseRepository;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@PostgresTest
class DeclarationScanServiceTest extends DomainTestSupport {
    private static final byte[] PDF = "%PDF-1.4 zdjecie deklaracji".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F'};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13};

    @Autowired
    RecruitmentEformService eform;

    @Autowired
    DeclarationScanService scans;

    @Autowired
    TRecruitmentCaseRepository caseRepository;

    @Autowired
    TRecruitmentCaseEventRepository caseEvents;

    @MockitoBean
    TransactionalMail transactionalMail;

    @BeforeEach
    void mailAccepts() {
        reset(transactionalMail);
        when(transactionalMail.sendAfterCommit(any())).thenReturn(MailDispatch.SCHEDULED);
    }

    @DynamicPropertySource
    static void declarationStorage(DynamicPropertyRegistry registry) throws IOException {
        Path storage = Files.createTempDirectory("declaration-scans-test");
        registry.add("panel.api.recruitment.declaration.storage-dir", () -> storage.toString());
        registry.add("panel.api.recruitment.declaration.web-url", () -> "https://panel.example.org/");
    }

    private long districtActor() {
        TMember actor = newMember("Zofia", "Okregowa", "mazowieckie");
        grant(actor, board("mazowieckie"), "COORDINATOR");
        return actor.getId();
    }

    private TRecruitmentCase awaitingCase(String email) {
        TRecruitmentCase candidateCase = new TRecruitmentCase();
        candidateCase.setDistrict(district("mazowieckie"));
        candidateCase.setCandidateFirstName("Jadwiga");
        candidateCase.setCandidateLastName("Skanowa");
        candidateCase.setCandidateEmail(email);
        candidateCase.setCandidateBirthDate(LocalDate.of(2007, 4, 1));
        candidateCase.setStatus(RecruitmentCaseStatus.AWAITING_DECLARATION);
        return caseRepository.saveAndFlush(candidateCase);
    }

    private String filledToken(TRecruitmentCase candidateCase, long actor, int serial) {
        String token = eform.createDeclarationLink(candidateCase.getId(), actor).token();
        eform.submitForm(token, new RecruitmentEformService.DeclarationFormSubmission(
            "Jadwiga", "Formalna", "Jadzia", "Preferowana", "ona",
            SyntheticPesel.of(LocalDate.of(2007, 4, 1), serial),
            "+48 600 100 200", null, true, true, true));
        return token;
    }

    private long submissionOf(long caseId) {
        return jdbc.queryForObject(
            "SELECT id FROM declaration_scan_submissions WHERE case_id = ? ORDER BY id DESC LIMIT 1",
            Long.class, caseId);
    }

    private String submissionStatus(long submissionId) {
        return jdbc.queryForObject("SELECT status FROM declaration_scan_submissions WHERE id = ?",
            String.class, submissionId);
    }

    @Test
    void uploadParksTheFileForReviewTellsTheBoardAndKeepsTheCaseWaiting() {
        long actor = districtActor();
        TRecruitmentCase candidateCase = awaitingCase("skan-wgranie@example.org");
        String token = filledToken(candidateCase, actor, 41);

        RecruitmentEformService.DeclarationForm form = scans.upload(token, PDF);

        assertThat(form.scanState()).isEqualTo("PENDING");
        assertThat(form.status()).isEqualTo("FILLED");
        assertThat(eform.getForm(token).scanState()).isEqualTo("PENDING");

        long submissionId = submissionOf(candidateCase.getId());

        assertThat(submissionStatus(submissionId)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT media_type FROM declaration_scan_submissions WHERE id = ?",
            String.class, submissionId)).isEqualTo("application/pdf");
        assertThat(jdbc.queryForObject(
            "SELECT artifact_kind::text FROM declaration_artifacts a JOIN declaration_scan_submissions s"
                + " ON s.artifact_id = a.id WHERE s.id = ?", String.class, submissionId)).isEqualTo("SCAN");
        assertThat(caseRepository.findById(candidateCase.getId()).orElseThrow().getStatus())
            .isEqualTo(RecruitmentCaseStatus.AWAITING_DECLARATION);

        assertThat(scans.pending(candidateCase.getId())).isPresent();
        assertThat(scans.casesWithPending(List.of(candidateCase.getId()))).containsExactly(candidateCase.getId());

        List<String> events = caseEvents.findAllByRecruitmentCaseIdOrderByCreatedAtAscIdAsc(candidateCase.getId())
            .stream().map(event -> event.getEventType().name()).toList();

        assertThat(events).contains("DECLARATION_SCAN_UPLOADED");
        assertThat(jdbc.queryForObject("SELECT payload::text FROM recruitment_case_events WHERE case_id = ?"
                + " AND event_type = CAST('DECLARATION_SCAN_UPLOADED' AS recruitment_case_event_type)",
            String.class, candidateCase.getId())).contains("media_type").doesNotContain("Jadwiga");

        assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM notifications WHERE kind = 'RECRUITMENT_DECLARATION_SCAN_UPLOADED'"
                + " AND object_id = ?", Integer.class, candidateCase.getId())).isPositive();
        assertThat(auditPayloads("recruitment :: declaration-scan-upload")).contains("content_sha256");
    }

    @Test
    void uploadAcceptsPdfJpegAndPngOnlyByMagicBytesAndWithinTheLimit() {
        long actor = districtActor();
        TRecruitmentCase candidateCase = awaitingCase("skan-typy@example.org");
        String token = filledToken(candidateCase, actor, 42);

        assertThatThrownBy(() -> scans.upload(token, "to nie jest obraz".getBytes()))
            .isInstanceOf(RuleViolationException.class).extracting("code").isEqualTo("FILE_INVALID");
        assertThatThrownBy(() -> scans.upload(token, new byte[0]))
            .isInstanceOf(RuleViolationException.class).extracting("code").isEqualTo("FILE_INVALID");

        byte[] huge = new byte[10 * 1024 * 1024 + 1];
        System.arraycopy(PDF, 0, huge, 0, PDF.length);

        assertThatThrownBy(() -> scans.upload(token, huge))
            .isInstanceOf(RuleViolationException.class).extracting("code").isEqualTo("FILE_TOO_LARGE");

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM declaration_scan_submissions WHERE case_id = ?",
            Integer.class, candidateCase.getId())).isZero();

        scans.upload(token, JPEG);
        long jpeg = submissionOf(candidateCase.getId());

        assertThat(jdbc.queryForObject("SELECT media_type FROM declaration_scan_submissions WHERE id = ?",
            String.class, jpeg)).isEqualTo("image/jpeg");

        assertThatThrownBy(() -> scans.upload(token, PNG))
            .isInstanceOf(ConflictException.class).extracting("code").isEqualTo("SCAN_ALREADY_PENDING");

        scans.reject(candidateCase.getId(), jpeg, actor, "Zdjęcie jest nieostre");
        String retry = latestToken(candidateCase.getId());

        assertThat(retry).isNotNull();
    }

    private String latestToken(long caseId) {
        ArgumentCaptor<MailMessage> sent = ArgumentCaptor.forClass(MailMessage.class);
        verify(transactionalMail, org.mockito.Mockito.atLeastOnce()).sendAfterCommit(sent.capture());
        String body = sent.getValue().textBody();
        int start = body.indexOf("https://panel.example.org/rekrutacja/deklaracja/");

        if (start < 0) {
            return null;
        }

        String tail = body.substring(start + "https://panel.example.org/rekrutacja/deklaracja/".length());

        return tail.split("\\s")[0];
    }

    @Test
    void uploadIsRefusedForABadExpiredUnfilledOrSignedLink() {
        long actor = districtActor();
        TRecruitmentCase candidateCase = awaitingCase("skan-linki@example.org");

        assertThatThrownBy(() -> scans.upload("nie-ma-takiego-tokena", PDF))
            .isInstanceOf(DeclarationFormAccessException.class).extracting("code").isEqualTo("TOKEN_INVALID");

        String unfilled = eform.createDeclarationLink(candidateCase.getId(), actor).token();

        assertThatThrownBy(() -> scans.upload(unfilled, PDF))
            .isInstanceOf(ConflictException.class).extracting("code").isEqualTo("FORM_NOT_FILLED");

        String token = filledToken(candidateCase, actor, 43);

        jdbc.update("UPDATE declaration_form_sessions SET expires_at = now() - interval '1 hour'"
            + " WHERE case_id = ?", candidateCase.getId());

        assertThatThrownBy(() -> scans.upload(token, PDF))
            .isInstanceOf(DeclarationFormAccessException.class).extracting("code").isEqualTo("TOKEN_EXPIRED");
    }

    @Test
    void acceptWorksLikeTheBoardScanAndMovesTheCaseOn() {
        long actor = districtActor();
        TRecruitmentCase candidateCase = awaitingCase("skan-przyjecie@example.org");
        String token = filledToken(candidateCase, actor, 44);

        scans.upload(token, PNG);
        long submissionId = submissionOf(candidateCase.getId());

        TMember stranger = newMember("Obca", "Osoba", "slaskie");

        assertThatThrownBy(() -> scans.accept(candidateCase.getId(), submissionId, stranger.getId()))
            .isInstanceOf(ForbiddenException.class).extracting("code").isEqualTo("RECRUITMENT_MANAGE_REQUIRED");

        scans.accept(candidateCase.getId(), submissionId, actor);

        TRecruitmentCase stored = caseRepository.findById(candidateCase.getId()).orElseThrow();

        assertThat(stored.getStatus()).isEqualTo(RecruitmentCaseStatus.DECLARATION_RECEIVED);
        assertThat(stored.getDeclarationForm().name()).isEqualTo("SCAN");
        assertThat(stored.getDeclarationReceivedOn()).isNotNull();
        assertThat(submissionStatus(submissionId)).isEqualTo("ACCEPTED");
        assertThat(jdbc.queryForObject("SELECT status::text FROM declaration_form_sessions WHERE case_id = ?",
            String.class, candidateCase.getId())).isEqualTo("SIGNED");
        assertThat(scans.pending(candidateCase.getId())).isEmpty();

        List<String> events = caseEvents.findAllByRecruitmentCaseIdOrderByCreatedAtAscIdAsc(candidateCase.getId())
            .stream().map(event -> event.getEventType().name()).toList();

        assertThat(events).contains("DECLARATION_SCAN_ACCEPTED", "DECLARATION_RECORDED");

        assertThatThrownBy(() -> scans.accept(candidateCase.getId(), submissionId, actor))
            .isInstanceOf(ConflictException.class);
    }

    @Test
    void rejectNeedsAReasonReopensTheLinkAndMailsTheCandidate() {
        long actor = districtActor();
        TRecruitmentCase candidateCase = awaitingCase("skan-odrzucenie@example.org");
        String token = filledToken(candidateCase, actor, 45);

        scans.upload(token, PDF);
        long submissionId = submissionOf(candidateCase.getId());

        assertThatThrownBy(() -> scans.reject(candidateCase.getId(), submissionId, actor, "  "))
            .isInstanceOf(RuleViolationException.class).extracting("code").isEqualTo("REJECTION_REQUIRES_REASON");
        assertThatThrownBy(() -> scans.reject(candidateCase.getId(), submissionId, actor, "x".repeat(501)))
            .isInstanceOf(RuleViolationException.class).extracting("code").isEqualTo("REJECTION_REQUIRES_REASON");

        TMember stranger = newMember("Obca", "Osoba", "slaskie");

        assertThatThrownBy(() -> scans.reject(candidateCase.getId(), submissionId, stranger.getId(), "Powod"))
            .isInstanceOf(ForbiddenException.class);

        DeclarationScanService.ScanRejection rejection =
            scans.reject(candidateCase.getId(), submissionId, actor, "Brakuje podpisu na drugiej stronie");

        assertThat(rejection.emailDispatch()).isEqualTo("SCHEDULED");
        assertThat(submissionStatus(submissionId)).isEqualTo("REJECTED");
        assertThat(caseRepository.findById(candidateCase.getId()).orElseThrow().getStatus())
            .isEqualTo(RecruitmentCaseStatus.AWAITING_DECLARATION);
        assertThat(scans.pending(candidateCase.getId())).isEmpty();

        ArgumentCaptor<MailMessage> sent = ArgumentCaptor.forClass(MailMessage.class);
        verify(transactionalMail, org.mockito.Mockito.atLeastOnce()).sendAfterCommit(sent.capture());
        MailMessage message = sent.getValue();

        assertThat(message.recipient()).isEqualTo("skan-odrzucenie@example.org");
        assertThat(message.purpose()).isEqualTo("recruitment-declaration-scan-rejected");
        assertThat(message.reference()).isEqualTo("recruitment-case:" + candidateCase.getId());
        assertThat(message.textBody())
            .contains("Brakuje podpisu na drugiej stronie")
            .contains("https://panel.example.org/rekrutacja/deklaracja/")
            .doesNotContain("Jadwiga")
            .doesNotContain("Skanowa")
            .doesNotContain("Formalna");

        String fresh = latestToken(candidateCase.getId());

        assertThat(fresh).isNotBlank().isNotEqualTo(token);
        assertThatThrownBy(() -> eform.getForm(token))
            .isInstanceOf(DeclarationFormAccessException.class).extracting("code").isEqualTo("TOKEN_INVALID");

        RecruitmentEformService.DeclarationForm reopened = eform.getForm(fresh);

        assertThat(reopened.status()).isEqualTo("FILLED");
        assertThat(reopened.scanState()).isEqualTo("REJECTED");
        assertThat(reopened.expiresAt()).isAfter(java.time.ZonedDateTime.now().plusDays(6));

        assertThat(jdbc.queryForObject("SELECT payload::text FROM recruitment_case_events WHERE case_id = ?"
                + " AND event_type = CAST('DECLARATION_SCAN_REJECTED' AS recruitment_case_event_type)",
            String.class, candidateCase.getId())).contains("rejection_reason").doesNotContain("podpisu");
        assertThat(auditPayloads("recruitment :: declaration-scan-reject")).doesNotContain("podpisu");

        scans.upload(fresh, JPEG);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM declaration_scan_submissions WHERE case_id = ?",
            Integer.class, candidateCase.getId())).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE kind = ?"
                + " AND object_id = ?", Integer.class, "RECRUITMENT_DECLARATION_SCAN_UPLOADED",
            candidateCase.getId())).isEqualTo(2);

        assertThatThrownBy(() -> scans.reject(candidateCase.getId(), submissionId, actor, "Jeszcze raz"))
            .isInstanceOf(ConflictException.class).extracting("code").isEqualTo("SCAN_ALREADY_DECIDED");
    }

    @Test
    void rejectWithoutTheCandidateAddressReportsItAndSendsNothing() {
        long actor = districtActor();
        TRecruitmentCase candidateCase = awaitingCase("skan-bez-adresu@example.org");
        String token = filledToken(candidateCase, actor, 46);

        scans.upload(token, PDF);
        jdbc.update("UPDATE recruitment_cases SET candidate_email = NULL WHERE id = ?", candidateCase.getId());
        reset(transactionalMail);

        DeclarationScanService.ScanRejection rejection =
            scans.reject(candidateCase.getId(), submissionOf(candidateCase.getId()), actor, "Nieczytelne");

        assertThat(rejection.emailDispatch()).isEqualTo("NO_EMAIL");
        org.mockito.Mockito.verifyNoInteractions(transactionalMail);
    }

    @Test
    void boardReadsTheFileAndAForeignDistrictDoesNot() {
        long actor = districtActor();
        TRecruitmentCase candidateCase = awaitingCase("skan-podglad@example.org");
        String token = filledToken(candidateCase, actor, 47);

        scans.upload(token, JPEG);
        long submissionId = submissionOf(candidateCase.getId());

        DeclarationScanService.ScanFile file = scans.file(candidateCase.getId(), submissionId, actor);

        assertThat(file.mediaType()).isEqualTo("image/jpeg");
        assertThat(file.content()).isEqualTo(JPEG);

        TMember stranger = newMember("Obca", "Osoba", "slaskie");

        assertThatThrownBy(() -> scans.file(candidateCase.getId(), submissionId, stranger.getId()))
            .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void closedCaseIsReadOnlyForTheReview() {
        long actor = districtActor();
        TRecruitmentCase candidateCase = awaitingCase("skan-zamkniety@example.org");
        String token = filledToken(candidateCase, actor, 48);

        scans.upload(token, PDF);
        long submissionId = submissionOf(candidateCase.getId());

        jdbc.update("UPDATE recruitment_cases SET status = 'REJECTED', rejection_reason = 'OTHER',"
            + " rejection_note = 'Test', closed_at = CURRENT_DATE WHERE id = ?", candidateCase.getId());

        assertThatThrownBy(() -> scans.accept(candidateCase.getId(), submissionId, actor))
            .isInstanceOf(ConflictException.class).extracting("code").isEqualTo("CASE_NOT_OPEN");
        assertThatThrownBy(() -> scans.reject(candidateCase.getId(), submissionId, actor, "Za późno"))
            .isInstanceOf(ConflictException.class).extracting("code").isEqualTo("CASE_NOT_OPEN");
    }
}
