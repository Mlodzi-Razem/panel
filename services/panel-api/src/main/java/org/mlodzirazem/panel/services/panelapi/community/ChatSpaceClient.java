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

/**
 * The Google Chat provider, one client for any number of spaces (a space is always passed as its immutable resource
 * name {@code spaces/...}). Implementations: disabled (default), demo (made-up data) and Google (Chat API v1).
 * Every failure is a {@link CommunityBackendException}; {@code isGone()} tells a deleted/forbidden space from an
 * outage. The Panel's own provider (PANEL_NATIVE) needs no client: it lives in the archive.
 */
public interface ChatSpaceClient {
    ChatMode mode();

    /** Checks that the space exists and is readable, and returns its current display name. */
    ChatSpaceInfo space(String spaceName);

    /** Threads of the space, most recently active first, at most {@code limit}. */
    List<ChatThread> listThreads(String spaceName, int limit);

    /** One page of the whole history (oldest first), for the history import. */
    ChatMessagesPage listAllMessages(String spaceName, @Nullable String pageToken);

    /** Starts a new thread whose starting message has the given text; returns it. */
    ChatThread createThread(String spaceName, String text);

    /** A link that opens the thread (or the space, when Chat has no stable thread link) in Google Chat. */
    String threadUrl(String spaceName, String threadName);

    String spaceUrl(String spaceName);

    /**
     * The direct-message space of the Panel MR Chat app with a Workspace user (found, or set up when there is none),
     * as the app and never as a user. The app must be installed for the user (an admin installs it domain-wide).
     * Implementations that cannot do it refuse with a {@link CommunityBackendException}.
     */
    default String directSpace(String userEmail) {
        throw new CommunityBackendException("CHAT_DM_UNSUPPORTED");
    }

    /**
     * Posts a card (title and an "open in the Panel" button) into the space as the Chat app. The card id makes the
     * message idempotent: posting the same id again is answered with a conflict that implementations treat as done.
     */
    default void sendCard(String spaceName, ChatCard card) {
        throw new CommunityBackendException("CHAT_DM_UNSUPPORTED");
    }
}
