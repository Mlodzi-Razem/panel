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

package org.mlodzirazem.panel.services.panelapi.directory.google;

import org.mlodzirazem.panel.services.panelapi.directory.api.DirectoryImplementation;
import org.mlodzirazem.panel.services.panelapi.directory.api.components.DirectoryInjectableComponent;
import org.mlodzirazem.panel.services.panelapi.directory.api.components.DirectoryUserProfileFetcher;
import org.mlodzirazem.panel.services.panelapi.directory.api.model.DirectoryUserProfile;

import java.util.Optional;

/**
 * The directory implementation backed by Google Workspace; selected by the provider only when
 * {@code panel.google.directory.enabled} is on and the mock directory is off.
 */
public class GoogleDirectoryImplementation implements DirectoryImplementation {
    private final GoogleDirectoryClient client;

    public GoogleDirectoryImplementation(GoogleDirectoryClient client) {
        this.client = client;
    }

    @SuppressWarnings("unchecked")
    @Override
    public <T extends DirectoryInjectableComponent> T injectService(Class<T> serviceClass) {
        if (serviceClass.equals(DirectoryUserProfileFetcher.class)) {
            return (T) new GoogleUserProfileFetcher(client);
        }

        throw new IllegalStateException("Unsupported service class " + serviceClass);
    }

    @Override
    public void close() {
        // nothing is held open: the token is cached in GoogleAccessToken
    }

    private record GoogleUserProfileFetcher(GoogleDirectoryClient client) implements DirectoryUserProfileFetcher {
        @Override
        public Optional<DirectoryUserProfile> fetchUserProfileById(String id) {
            return client.getUser(id).map(GoogleUserProfileFetcher::profile);
        }

        @Override
        public Optional<DirectoryUserProfile> fetchUserProfileByEmail(String email) {
            return client.getUser(email).map(GoogleUserProfileFetcher::profile);
        }

        /** The Directory carries no separate preferred name for the Panel; the address stands in. */
        private static DirectoryUserProfile profile(GoogleUser user) {
            return new DirectoryUserProfile(user.id(), user.primaryEmail(), user.primaryEmail());
        }
    }
}
