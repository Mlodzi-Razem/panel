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

package org.mlodzirazem.panel.services.panelapi.directory.google;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.directory.sync.ProfileSyncPort;
import org.mlodzirazem.panel.services.panelapi.directory.sync.ProfileSyncProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** {@link ProfileSyncPort} over the Directory API; {@link Mode#DISABLED} when the directory client is not there. */
@Component
@ConditionalOnProperty(name = "panel.google.profile-sync.provider", havingValue = "google", matchIfMissing = true)
@EnableConfigurationProperties({ProfileSyncProperties.class, GoogleDirectoryProperties.class})
class GoogleProfileSyncAdapter implements ProfileSyncPort {
    private final ObjectProvider<GoogleDirectoryClient> client;
    private final ProfileSyncProperties properties;
    private final GoogleDirectoryProperties directory;

    GoogleProfileSyncAdapter(ObjectProvider<GoogleDirectoryClient> client, ProfileSyncProperties properties,
                             GoogleDirectoryProperties directory) {
        this.client = client;
        this.properties = properties;
        this.directory = directory;
    }

    @Override
    public Mode mode() {
        if (!properties.enabled() || client.getIfAvailable() == null) {
            return Mode.DISABLED;
        }

        return properties.dryRun() || !directory.writeEnabled() ? Mode.DRY_RUN : Mode.LIVE;
    }

    @Override
    public Optional<RemoteProfile> read(String email) {
        GoogleDirectoryClient google = active();

        try {
            return google.getProfile(email).map(p -> new RemoteProfile(p.title(), p.department(), p.buildingId(),
                p.thumbnailPhotoUrl()));
        } catch (GoogleDirectoryException e) {
            throw new ProfileSyncException(e.code().name());
        }
    }

    @Override
    public boolean write(String email, String title, String department, @Nullable String buildingId) {
        if (mode() != Mode.LIVE) {
            throw new ProfileSyncException(GoogleDirectoryException.Code.WRITES_DISABLED.name());
        }

        try {
            return active().patchProfile(email, title, department, buildingId, properties.floorName());
        } catch (GoogleDirectoryException e) {
            throw new ProfileSyncException(e.code().name());
        }
    }

    @Override
    public boolean ensureBuilding(String buildingId, String name, boolean apply) {
        GoogleDirectoryClient google = active();

        try {
            return google.ensureBuilding(buildingId, name, properties.floorName(), apply && mode() == Mode.LIVE);
        } catch (GoogleDirectoryException e) {
            throw new ProfileSyncException(e.code().name());
        }
    }

    private GoogleDirectoryClient active() {
        GoogleDirectoryClient google = client.getIfAvailable();

        if (google == null) {
            throw new ProfileSyncException(GoogleDirectoryException.Code.DISABLED.name());
        }

        return google;
    }
}
