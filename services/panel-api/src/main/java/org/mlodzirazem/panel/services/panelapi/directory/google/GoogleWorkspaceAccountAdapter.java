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

import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceAccountPort;
import org.mlodzirazem.panel.services.panelapi.directory.sync.WorkspaceProvisioningProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@ConditionalOnProperty(name = "panel.google.provisioning.provider", havingValue = "google", matchIfMissing = true)
@EnableConfigurationProperties({WorkspaceProvisioningProperties.class, GoogleDirectoryProperties.class})
class GoogleWorkspaceAccountAdapter implements WorkspaceAccountPort {
    private final ObjectProvider<GoogleDirectoryClient> client;
    private final WorkspaceProvisioningProperties properties;
    private final GoogleDirectoryProperties directory;

    GoogleWorkspaceAccountAdapter(ObjectProvider<GoogleDirectoryClient> client, WorkspaceProvisioningProperties properties,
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
    public String domain() {
        return directory.workspaceDomain();
    }

    @Override
    public Optional<RemoteAccount> find(String address) {
        try {
            return active().getUser(address)
                .map(u -> new RemoteAccount(u.id(), u.primaryEmail(), u.memberNumber()));
        } catch (GoogleDirectoryException e) {
            throw new AccountFailure(e.code().name());
        }
    }

    @Override
    public boolean addressTaken(String address) {
        GoogleDirectoryClient google = active();

        try {
            return google.getUser(address).isPresent() || google.groupExists(address);
        } catch (GoogleDirectoryException e) {
            throw new AccountFailure(e.code().name());
        }
    }

    @Override
    public RemoteAccount create(NewAccount account) {
        if (mode() != Mode.LIVE) {
            throw new AccountFailure(GoogleDirectoryException.Code.WRITES_DISABLED.name());
        }

        try {
            GoogleUser user = active().createUser(account.address(), account.givenName(), account.familyName(),
                account.memberNumber(), account.orgUnitPath(), account.password());
            return new RemoteAccount(user.id(), user.primaryEmail(), user.memberNumber());
        } catch (GoogleDirectoryException e) {
            throw new AccountFailure(e.code().name());
        }
    }

    @Override
    public void setPassword(String address, String password) {
        if (mode() != Mode.LIVE) {
            throw new AccountFailure(GoogleDirectoryException.Code.WRITES_DISABLED.name());
        }

        try {
            active().setPassword(address, password);
        } catch (GoogleDirectoryException e) {
            throw new AccountFailure(e.code().name());
        }
    }

    private GoogleDirectoryClient active() {
        GoogleDirectoryClient google = client.getIfAvailable();

        if (google == null) {
            throw new AccountFailure(GoogleDirectoryException.Code.DISABLED.name());
        }

        return google;
    }
}
