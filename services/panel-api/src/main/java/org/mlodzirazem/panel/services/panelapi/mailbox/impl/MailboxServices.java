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

package org.mlodzirazem.panel.services.panelapi.mailbox.impl;

import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleUserTokens;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxProperties;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxService;
import org.mlodzirazem.panel.services.panelapi.mailbox.PeopleDirectory;
import org.springframework.jdbc.core.simple.JdbcClient;

public final class MailboxServices {
    private MailboxServices() {
    }

    public static MailboxService create(GoogleUserTokens tokens, AuditLog auditLog, MailboxProperties properties,
                                        JdbcClient jdbc) {
        return new DefaultMailboxService(tokens, new GmailClient(properties.gmailBaseUrl()),
            new ImageProxy(properties.imageProxyKey()), auditLog, MailDirectory.of(jdbc), properties.cacheSeconds());
    }

    public static PeopleDirectory people(JdbcClient jdbc) {
        MailDirectory directory = MailDirectory.of(jdbc);

        return directory::people;
    }
}
