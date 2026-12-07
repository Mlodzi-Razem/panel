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

package org.mlodzirazem.panel.services.panelapi.persistence.entity.recruitment;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface TDeclarationScanSubmissionRepository extends JpaRepository<TDeclarationScanSubmission, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from TDeclarationScanSubmission s where s.id = :id and s.recruitmentCase.id = :caseId")
    Optional<TDeclarationScanSubmission> findByIdAndCaseForUpdate(@Param("id") long id, @Param("caseId") long caseId);

    Optional<TDeclarationScanSubmission> findByIdAndRecruitmentCaseId(long id, long caseId);

    Optional<TDeclarationScanSubmission> findFirstByRecruitmentCaseIdAndStatus(long caseId, DeclarationScanStatus status);

    Optional<TDeclarationScanSubmission> findFirstBySessionIdOrderByIdDesc(long sessionId);

    @Query("select s.recruitmentCase.id from TDeclarationScanSubmission s"
        + " where s.recruitmentCase.id in :ids and s.status = :status and s.recruitmentCase.status = :caseStatus")
    List<Long> findCaseIdsWithStatus(@Param("ids") Collection<Long> ids, @Param("status") DeclarationScanStatus status,
                                     @Param("caseStatus") RecruitmentCaseStatus caseStatus);

    @Modifying(flushAutomatically = true)
    @Query(value = "UPDATE declaration_scan_submissions SET rejection_reason = NULL"
        + " WHERE case_id = :caseId AND rejection_reason IS NOT NULL", nativeQuery = true)
    int clearReasons(@Param("caseId") long caseId);
}
