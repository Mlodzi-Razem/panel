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

package org.mlodzirazem.panel.services.panelapi.persistence.entity.community;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface TChatMessageRepository extends JpaRepository<TChatMessage, Long> {
    Optional<TChatMessage> findByBindingIdAndMessageName(long bindingId, String messageName);

    @Query("select m from TChatMessage m where m.bindingId = :binding and m.deletedAt is null order by m.createdAt")
    List<TChatMessage> findLive(@Param("binding") long bindingId);

    List<TChatMessage> findByAuthorMemberId(long memberId);

    @Query("select m from TChatMessage m where m.threadName = :thread and m.bindingId = :binding order by m.createdAt")
    List<TChatMessage> findThread(@Param("binding") long bindingId, @Param("thread") String thread);

    long deleteByCreatedAtBefore(ZonedDateTime cutoff);
}
