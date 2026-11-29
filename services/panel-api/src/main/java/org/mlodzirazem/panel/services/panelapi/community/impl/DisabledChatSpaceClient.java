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

package org.mlodzirazem.panel.services.panelapi.community.impl;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.community.ChatMessagesPage;
import org.mlodzirazem.panel.services.panelapi.community.ChatMode;
import org.mlodzirazem.panel.services.panelapi.community.ChatSpaceClient;
import org.mlodzirazem.panel.services.panelapi.community.ChatSpaceInfo;
import org.mlodzirazem.panel.services.panelapi.community.ChatThread;
import org.mlodzirazem.panel.services.panelapi.community.CommunityBackendException;

import java.util.List;

/** The default: the Chat provider is off. Every call is "unavailable"; the Panel serves the archive instead. */
final class DisabledChatSpaceClient implements ChatSpaceClient {
    @Override
    public ChatMode mode() {
        return ChatMode.DISABLED;
    }

    @Override
    public ChatSpaceInfo space(String spaceName) {
        throw new CommunityBackendException("CHAT_DISABLED");
    }

    @Override
    public List<ChatThread> listThreads(String spaceName, int limit) {
        throw new CommunityBackendException("CHAT_DISABLED");
    }

    @Override
    public ChatMessagesPage listAllMessages(String spaceName, @Nullable String pageToken) {
        throw new CommunityBackendException("CHAT_DISABLED");
    }

    @Override
    public ChatThread createThread(String spaceName, String text) {
        throw new CommunityBackendException("CHAT_DISABLED");
    }

    @Override
    public String threadUrl(String spaceName, String threadName) {
        return "";
    }

    @Override
    public String spaceUrl(String spaceName) {
        return "";
    }
}
