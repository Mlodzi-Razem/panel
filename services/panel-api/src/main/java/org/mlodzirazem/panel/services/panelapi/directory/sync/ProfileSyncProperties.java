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

package org.mlodzirazem.panel.services.panelapi.directory.sync;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code panel.google.profile-sync.*}: the mirror of the member's business card in Google (job title, department,
 * office). Off by default; with {@code dry-run} (the default once enabled) it only logs which fields differ, by member
 * number and field name.
 *
 * @param enabled        master switch
 * @param dryRun         compare and log only
 * @param provider       {@code google} (the Directory API) or {@code memory} (an in-process stand-in for dev and tests)
 * @param titleSeparator separates the functions in the job title
 * @param memberTitle    the title of a member without a function
 * @param maxTitleLength longer titles are cut with an ellipsis
 * @param buildingPrefix an office id is this prefix followed by the district id
 * @param floorName      the single floor every office gets
 * @param reconcileCron  the nightly reconciliation (UTC)
 */
@ConfigurationProperties("panel.google.profile-sync")
public record ProfileSyncProperties(
    @DefaultValue("false") boolean enabled,
    @DefaultValue("true") boolean dryRun,
    @DefaultValue("google") String provider,
    @DefaultValue(" · ") String titleSeparator,
    @DefaultValue("Członek") String memberTitle,
    @DefaultValue("200") int maxTitleLength,
    @DefaultValue("okreg-") String buildingPrefix,
    @DefaultValue("0") String floorName,
    @DefaultValue("0 45 1 * * *") String reconcileCron
) {
}
