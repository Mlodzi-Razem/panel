/*
 * Copyright (C)  2025 Stowarzyszenie Młodzi Razem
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

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;

import java.time.ZonedDateTime;

public interface RecruitmentEformService {
    static RuleViolationException declarationBlocked() {
        return new RuleViolationException("DECLARATION_BLOCKED", "Deklaracja nie może być przyjęta");
    }

    DeclarationLink createDeclarationLink(long caseId, long actorMemberId);

    DeclarationForm getForm(String token);

    record DeclarationFormSubmission(
        @Nullable String formalFirstName,
        @Nullable String formalLastName,
        @Nullable String preferredFirstName,
        @Nullable String preferredLastName,
        @Nullable String pronouns,
        @Nullable String personalId,
        @Nullable String phone,
        @Nullable String email,
        boolean imageConsent,
        boolean specialCategoryConsent,
        boolean infoDutyAcknowledged
    ) {
    }

    DeclarationForm submitForm(String token, DeclarationFormSubmission submission);

    byte[] declarationPdf(String token);

    DeclarationForm attachSignedDeclaration(String token, byte[] pdfBytes);

    DeclarationForm attachScan(long caseId, long actorMemberId, byte[] pdfBytes,
                               @Nullable DeclarationFormSubmission data);

    void correctCandidateData(long caseId, long actorMemberId, CandidateDataCorrection correction);

    record CandidateDataCorrection(
        @Nullable String formalFirstName,
        @Nullable String formalLastName,
        @Nullable String preferredFirstName,
        @Nullable String preferredLastName,
        @Nullable String pronouns,
        @Nullable String personalId,
        @Nullable String reason
    ) {
    }

    record DeclarationLink(String token, String formUrl, ZonedDateTime expiresAt, String emailDispatch) {
        public static final String NO_EMAIL = "NO_EMAIL";
    }

    record DeclarationForm(String status, @Nullable ZonedDateTime expiresAt, @Nullable String greeting,
                           @Nullable String pdfUrl, @Nullable String scanState) {
        public DeclarationForm(String status, @Nullable ZonedDateTime expiresAt, @Nullable String greeting,
                               @Nullable String pdfUrl) {
            this(status, expiresAt, greeting, pdfUrl, null);
        }
    }
}
