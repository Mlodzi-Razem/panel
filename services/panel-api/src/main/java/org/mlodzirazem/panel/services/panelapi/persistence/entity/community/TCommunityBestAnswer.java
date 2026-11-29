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

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.ZonedDateTime;

/** The "best answer" of a question thread: kept in the Panel, one reply per thread. */
@Getter
@Setter
@Entity
@Table(name = "community_best_answers")
public class TCommunityBestAnswer {
    @Id
    @Column(name = "thread_id", nullable = false)
    private String threadId;

    @Column(name = "reply_id", nullable = false)
    private String replyId;

    @Column(name = "marked_by_id", nullable = false)
    private long markedById;

    @Column(name = "marked_at", nullable = false)
    private ZonedDateTime markedAt;
}
