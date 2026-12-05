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

package org.mlodzirazem.panel.services.panelapi.chatclient.impl;

import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientProperties;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientService;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleUserTokens;

public final class ChatClientServices {
    private ChatClientServices() {
    }

    public static ChatClientService create(GoogleUserTokens tokens, AuditLog auditLog, ChatClientProperties properties) {
        return new DefaultChatClientService(tokens, new ChatApiClient(properties.chatBaseUrl()), auditLog,
            properties.cacheSeconds());
    }
}
