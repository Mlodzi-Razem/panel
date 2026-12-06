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
package org.mlodzirazem.panel.services.panelapi.elections;

import org.jspecify.annotations.Nullable;

import java.time.Instant;

public record Election(
    long id,
    String title,
    ElectionKind kind,
    @Nullable Long districtBodyId,
    long kkwBodyId,
    String decisionReference,
    ElectionState state,
    ElectionSchedule schedule,
    int trusteeThreshold,
    @Nullable String beleniosUuid,
    @Nullable String electionFingerprint,
    Instant createdAt,
    @Nullable ElectionParameters parameters,
    @Nullable BallotMode ballotMode
) {
}
