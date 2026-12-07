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

import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;

public interface DeclarationScanService {
    RecruitmentEformService.DeclarationForm upload(String token, byte[] content);

    ScanFile file(long caseId, long submissionId, long actorMemberId);

    void accept(long caseId, long submissionId, long actorMemberId);

    ScanRejection reject(long caseId, long submissionId, long actorMemberId, String reason);

    Optional<PendingScan> pending(long caseId);

    Set<Long> casesWithPending(Collection<Long> caseIds);

    record ScanFile(byte[] content, String mediaType) {
    }

    record PendingScan(long id, String mediaType, ZonedDateTime uploadedAt) {
    }

    record ScanRejection(String emailDispatch) {
    }
}
