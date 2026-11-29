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

package org.mlodzirazem.panel.services.panelapi.recruitment;

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.RecruitmentCaseStatus;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.RecruitmentRejectionReason;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.RecruitmentSource;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment.TRecruitmentCase;
import org.mlodzirazem.panel.services.panelapi.recruitment.RecruitmentDuplicateWarnings.Kind;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** REK package: the OTHER rejection reason with its note, and the soft duplicate e-mail hints. */
@SpringBootTest
@PostgresTest
class RecruitmentRejectionNoteAndDuplicatesTest extends DomainTestSupport {
    @Autowired
    RecruitmentCaseService recruitmentCases;

    @Autowired
    RecruitmentDuplicateWarnings duplicates;

    private TMember operator() {
        return newMember("Halina", "Kordynatorka", "mazowieckie");
    }

    private TRecruitmentCase open(String email, String districtSlug) {
        Map<RecruitmentCandidateField, Object> values = new EnumMap<>(RecruitmentCandidateField.class);
        values.put(RecruitmentCandidateField.FIRST_NAME, "Kandydat");
        values.put(RecruitmentCandidateField.LAST_NAME, "Kandydacki");
        values.put(RecruitmentCandidateField.EMAIL, email);

        return recruitmentCases.create(new NewRecruitmentCase(district(districtSlug).getId(),
            RecruitmentSource.MANUAL, values), operator().getId());
    }

    // ---- OTHER + note ------------------------------------------------------------------------------------------

    @Test
    void otherRequiresANoteAndTheNoteStaysOnTheCaseWithNamesOnlyInTheTrail() {
        TMember actor = operator();
        TRecruitmentCase first = open("inny1@example.org", "mazowieckie");

        assertThatThrownBy(() -> recruitmentCases.transition(first.getId(), RecruitmentCaseStatus.REJECTED,
            RecruitmentRejectionReason.OTHER, "   ", actor.getId()))
            .isInstanceOf(RuleViolationException.class).extracting("code").isEqualTo("REJECTION_NOTE_REQUIRED");
        assertThat(recruitmentCases.get(first.getId()).getStatus()).isEqualTo(RecruitmentCaseStatus.NEW);

        recruitmentCases.transition(first.getId(), RecruitmentCaseStatus.REJECTED,
            RecruitmentRejectionReason.OTHER, "  Wycofał się z powodów osobistych  ", actor.getId());

        TRecruitmentCase closed = recruitmentCases.get(first.getId());
        assertThat(closed.getRejectionReason()).isEqualTo(RecruitmentRejectionReason.OTHER);
        assertThat(closed.getRejectionNote()).isEqualTo("Wycofał się z powodów osobistych");

        String trail = auditPayloads("recruitment :: case-transition") + jdbc.queryForList(
            "SELECT payload::text FROM recruitment_case_events WHERE case_id = ?", String.class, first.getId());
        assertThat(trail).contains("rejection_note").doesNotContain("Wycofał");
    }

    @Test
    void otherIsAllowedOnEveryIntakeStageAndTheNoteIsOptionalForOtherReasons() {
        TMember actor = operator();

        for (RecruitmentCaseStatus stage : List.of(RecruitmentCaseStatus.NEW, RecruitmentCaseStatus.IN_PROGRESS,
            RecruitmentCaseStatus.NO_CONTACT, RecruitmentCaseStatus.AWAITING_DECLARATION)) {
            TRecruitmentCase candidateCase = open("etap-" + stage.name().toLowerCase() + "@example.org",
                "mazowieckie");
            advance(candidateCase.getId(), stage, actor);

            recruitmentCases.transition(candidateCase.getId(), RecruitmentCaseStatus.REJECTED,
                RecruitmentRejectionReason.OTHER, "Powód " + stage, actor.getId());

            assertThat(recruitmentCases.get(candidateCase.getId()).getRejectionReason())
                .isEqualTo(RecruitmentRejectionReason.OTHER);
        }

        TRecruitmentCase noNote = open("bez-notatki@example.org", "mazowieckie");
        recruitmentCases.transition(noNote.getId(), RecruitmentCaseStatus.REJECTED,
            RecruitmentRejectionReason.FALSE_ENTRY, null, actor.getId());
        assertThat(recruitmentCases.get(noNote.getId()).getRejectionNote()).isNull();

        TRecruitmentCase withNote = open("z-notatka@example.org", "mazowieckie");
        recruitmentCases.transition(withNote.getId(), RecruitmentCaseStatus.REJECTED,
            RecruitmentRejectionReason.FALSE_ENTRY, "Żart", actor.getId());
        assertThat(recruitmentCases.get(withNote.getId()).getRejectionNote()).isEqualTo("Żart");
    }

    @Test
    void awaitingDeclarationOffersExactlyTheThreeReasons() {
        TMember actor = operator();
        TRecruitmentCase candidateCase = open("czeka@example.org", "mazowieckie");
        advance(candidateCase.getId(), RecruitmentCaseStatus.AWAITING_DECLARATION, actor);

        // the timeline names the stage each status change moved to (a code, never a value)
        assertThat(jdbc.queryForList("SELECT payload ->> 'to' FROM recruitment_case_events WHERE case_id = ? "
            + "AND event_type = 'STATUS_CHANGED' ORDER BY id", String.class, candidateCase.getId()))
            .containsExactly("IN_PROGRESS", "AWAITING_DECLARATION");

        RecruitmentCaseTransitionOption rejection = recruitmentCases.availableTransitions(candidateCase.getId())
            .stream().filter(option -> option.target() == RecruitmentCaseStatus.REJECTED).findFirst().orElseThrow();
        assertThat(rejection.rejectionReasons()).containsExactlyInAnyOrder(
            RecruitmentRejectionReason.NO_DECLARATION, RecruitmentRejectionReason.FALSE_ENTRY,
            RecruitmentRejectionReason.OTHER);

        assertThatThrownBy(() -> recruitmentCases.transition(candidateCase.getId(), RecruitmentCaseStatus.REJECTED,
            RecruitmentRejectionReason.NOT_FIT, null, actor.getId()))
            .isInstanceOf(RuleViolationException.class)
            .extracting("code").isEqualTo("REJECTION_REASON_NOT_ALLOWED");
    }

    @Test
    void theSchemaBacksTheNoteRules() {
        TMember actor = operator();
        TRecruitmentCase candidateCase = open("schemat@example.org", "mazowieckie");

        assertThatThrownBy(() -> jdbc.update("UPDATE recruitment_cases SET status = 'REJECTED', "
            + "rejection_reason = 'OTHER', closed_at = CURRENT_DATE WHERE id = ?", candidateCase.getId()))
            .hasMessageContaining("recruitment_cases_rejection_other_note_check");
        assertThatThrownBy(() -> jdbc.update("UPDATE recruitment_cases SET rejection_note = 'x' WHERE id = ?",
            candidateCase.getId()))
            .hasMessageContaining("recruitment_cases_rejection_note_check");
        assertThat(actor).isNotNull();
    }

    private void advance(long caseId, RecruitmentCaseStatus stage, TMember actor) {
        switch (stage) {
            case NEW -> {
            }
            case IN_PROGRESS -> recruitmentCases.transition(caseId, RecruitmentCaseStatus.IN_PROGRESS, null,
                actor.getId());
            case NO_CONTACT -> {
                recruitmentCases.transition(caseId, RecruitmentCaseStatus.NO_CONTACT, null, actor.getId());
            }
            case AWAITING_DECLARATION -> {
                recruitmentCases.transition(caseId, RecruitmentCaseStatus.IN_PROGRESS, null, actor.getId());
                recruitmentCases.transition(caseId, RecruitmentCaseStatus.AWAITING_DECLARATION, null,
                    actor.getId());
            }
            default -> throw new IllegalArgumentException(stage.name());
        }
    }

    // ---- duplicate hints ---------------------------------------------------------------------------------------

    @Test
    void membersAreFoundByDomainEmailAliasAndPrivateEmailInAnyDistrictCaseInsensitively() {
        TMember inSilesia = newMember("Ala", "Slaska", "slaskie");
        String domainEmail = jdbc.queryForObject("SELECT domain_email FROM members WHERE id = ?", String.class,
            inSilesia.getId());
        jdbc.update("UPDATE members SET domain_email_aliases = ARRAY['alias.slaska@example.org'], "
            + "private_emails = ARRAY['Prywatny.Slaska@Example.org'] WHERE id = ?", inSilesia.getId());
        Long district = district("mazowieckie").getId();

        for (String probe : List.of(domainEmail.toUpperCase(), "  alias.slaska@example.org ",
            "prywatny.slaska@example.org")) {
            List<RecruitmentDuplicateWarnings.Warning> warnings = duplicates.forEmail(probe, district, null, null,
                true);
            assertThat(warnings).as(probe).hasSize(1);
            assertThat(warnings.getFirst().kind()).isEqualTo(Kind.MEMBER);
            assertThat(warnings.getFirst().memberRef().id()).isEqualTo(inSilesia.getId());
        }

        List<RecruitmentDuplicateWarnings.Warning> hidden = duplicates.forEmail(domainEmail, district, null, null,
            false);
        assertThat(hidden).hasSize(1);
        assertThat(hidden.getFirst().memberRef()).isNull();

        assertThat(duplicates.forEmail("nikt@example.org", district, null, null, true)).isEmpty();
        assertThat(duplicates.forEmail("  ", district, null, null, true)).isEmpty();
        assertThat(duplicates.forEmail(null, district, null, null, true)).isEmpty();
    }

    @Test
    void anOpenCaseInAnotherDistrictWarnsButTheOwnDistrictDoesNot() {
        TRecruitmentCase inSilesia = open("wspolny@example.org", "slaskie");
        Long mazovia = district("mazowieckie").getId();

        List<RecruitmentDuplicateWarnings.Warning> warnings = duplicates.forEmail("Wspolny@example.org", mazovia,
            null, null, true);
        assertThat(warnings).hasSize(1);
        assertThat(warnings.getFirst().kind()).isEqualTo(Kind.OPEN_CASE_OTHER_DISTRICT);
        assertThat(warnings.getFirst().districtName()).isEqualTo(district("slaskie").getName());

        // the same district is the existing block, not a hint; the case never warns about itself
        assertThat(duplicates.forEmail("wspolny@example.org", district("slaskie").getId(), null, null, true))
            .isEmpty();
        assertThat(duplicates.forEmail("wspolny@example.org", mazovia, inSilesia.getId(), null, true)).isEmpty();

        recruitmentCases.transition(inSilesia.getId(), RecruitmentCaseStatus.REJECTED,
            RecruitmentRejectionReason.FALSE_ENTRY, operator().getId());
        assertThat(duplicates.forEmail("wspolny@example.org", mazovia, null, null, true)).isEmpty();
    }

    @Test
    void aPendingSubmissionWarnsExceptForItself() {
        jdbc.update("INSERT INTO recruitment_intakes (first_name, last_name, email, birth_date, consent_version, "
            + "consented_at) VALUES ('Zgloszona', 'Osoba', 'zgloszenie@example.org', DATE '2008-01-01', 'v1', "
            + "CURRENT_TIMESTAMP)");
        Long intakeId = jdbc.queryForObject("SELECT id FROM recruitment_intakes", Long.class);
        Long district = district("mazowieckie").getId();

        List<RecruitmentDuplicateWarnings.Warning> warnings = duplicates.forEmail("ZGLOSZENIE@example.org", district,
            null, null, true);
        assertThat(warnings).extracting(RecruitmentDuplicateWarnings.Warning::kind)
            .containsExactly(Kind.PENDING_INTAKE);

        assertThat(duplicates.forEmail("zgloszenie@example.org", district, null, intakeId, true)).isEmpty();
    }
}
