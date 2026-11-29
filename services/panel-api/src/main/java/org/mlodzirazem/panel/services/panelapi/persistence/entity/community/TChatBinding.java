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

import java.time.ZonedDateTime;

/**
 * The link between something in the Panel (a community, an organ, a district, a group) and a Chat space, or the
 * Panel's own store. {@code spaceName} is the immutable {@code spaces/...} resource name; the display name is only
 * a cache. Values of the text columns are the names of the enums in the community module.
 */
@Getter
@Setter
@Entity
@Table(name = "chat_channel_bindings")
@SequenceGenerator(name = "seq_chat_channel_bindings_id", sequenceName = "seq_chat_channel_bindings_id", allocationSize = 1)
public class TChatBinding {
    @Id
    @GeneratedValue(generator = "seq_chat_channel_bindings_id", strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(name = "owner_kind", nullable = false)
    private String ownerKind;

    @Column(name = "owner_ref", nullable = false)
    private String ownerRef;

    @Column(name = "purpose", nullable = false)
    private String purpose = "GENERAL";

    @Column(name = "provider", nullable = false)
    private String provider;

    @Column(name = "space_name")
    private @Nullable String spaceName;

    @Column(name = "display_name_cached")
    private @Nullable String displayNameCached;

    @Column(name = "membership_group")
    private @Nullable String membershipGroup;

    @Column(name = "drive_folder_url")
    private @Nullable String driveFolderUrl;

    @Column(name = "state", nullable = false)
    private String state = "ACTIVE";

    @Column(name = "missing_since")
    private @Nullable ZonedDateTime missingSince;

    @Column(name = "last_seen_at")
    private @Nullable ZonedDateTime lastSeenAt;

    @Column(name = "last_error_code")
    private @Nullable String lastErrorCode;

    @Column(name = "created_by_id")
    private @Nullable Long createdById;

    @Column(name = "created_at", nullable = false)
    private ZonedDateTime createdAt;

    @Column(name = "updated_by_id")
    private @Nullable Long updatedById;

    @Column(name = "updated_at")
    private @Nullable ZonedDateTime updatedAt;
}
