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

package org.mlodzirazem.panel.services.panelapi.community;

import java.util.List;

import org.jspecify.annotations.Nullable;

public interface ChatSpaceClient {
    ChatMode mode();

    ChatSpaceInfo space(String spaceName);

    default ChatSpaceInfo spaceAs(String bearer, String spaceName) {
        return space(spaceName);
    }

    List<ChatThread> listThreads(String spaceName, int limit);

    ChatMessagesPage listAllMessages(String spaceName, @Nullable String pageToken);

    ChatThread createThread(String spaceName, String text);

    default List<ChatThread> listThreadsAs(String bearer, String spaceName, int limit) {
        return listThreads(spaceName, limit);
    }

    default ChatWindow windowAs(String bearer, String spaceName, int limit) {
        return new ChatWindow(listThreadsAs(bearer, spaceName, limit), java.util.Set.of(), null);
    }

    default ChatThread createThreadAs(String bearer, String spaceName, String text) {
        return createThread(spaceName, text);
    }

    default void replyAs(String bearer, String spaceName, String threadName, String text) {
        throw new CommunityBackendException("CHAT_REPLY_UNSUPPORTED");
    }

    default void reactAs(String bearer, @Nullable String user, String messageName, String emoji) {
        throw new CommunityBackendException("CHAT_REACTION_UNSUPPORTED");
    }

    String threadUrl(String spaceName, String threadName);

    String spaceUrl(String spaceName);

    default String directSpace(String userEmail) {
        throw new CommunityBackendException("CHAT_DM_UNSUPPORTED");
    }

    default void sendCard(String spaceName, ChatCard card) {
        throw new CommunityBackendException("CHAT_DM_UNSUPPORTED");
    }
}
