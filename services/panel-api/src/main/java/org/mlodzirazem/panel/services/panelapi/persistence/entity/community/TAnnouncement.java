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
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

import java.time.LocalDate;
import java.time.ZonedDateTime;

/**
 * An organ announcement of the start page. Append-only: the database allows only the one-time withdrawal
 * ({@code withdrawnAt}/{@code withdrawnById}); nothing else is ever updated and nothing is deleted.
 */
@Getter
@Setter
@Entity
@Table(name = "announcements")
@SequenceGenerator(name = "seq_announcements_id", sequenceName = "seq_announcements_id", allocationSize = 1)
public class TAnnouncement {
    @Id
    @GeneratedValue(generator = "seq_announcements_id", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "body_id", nullable = false)
    private long bodyId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "content")
    private @Nullable String content;

    @Column(name = "link_url")
    private @Nullable String linkUrl;

    @Column(name = "urgent_until")
    private @Nullable LocalDate urgentUntil;

    @Column(name = "published_by_id", nullable = false)
    private long publishedById;

    @Column(name = "published_at", nullable = false)
    private ZonedDateTime publishedAt;

    @Column(name = "withdrawn_by_id")
    private @Nullable Long withdrawnById;

    @Column(name = "withdrawn_at")
    private @Nullable ZonedDateTime withdrawnAt;
}
