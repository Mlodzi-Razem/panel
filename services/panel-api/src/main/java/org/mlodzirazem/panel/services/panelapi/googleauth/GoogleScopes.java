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

package org.mlodzirazem.panel.services.panelapi.googleauth;

import java.util.Set;

public final class GoogleScopes {
    public static final String GMAIL_MODIFY = "https://www.googleapis.com/auth/gmail.modify";
    public static final String CHAT_SPACES_READONLY = "https://www.googleapis.com/auth/chat.spaces.readonly";
    public static final String CHAT_MESSAGES = "https://www.googleapis.com/auth/chat.messages";
    public static final String CHAT_MEMBERSHIPS_READONLY = "https://www.googleapis.com/auth/chat.memberships.readonly";
    public static final String CHAT_READSTATE_READONLY = "https://www.googleapis.com/auth/chat.users.readstate.readonly";

    public static final Set<String> PANEL = Set.of(
        GMAIL_MODIFY,
        CHAT_SPACES_READONLY,
        CHAT_MESSAGES,
        CHAT_MEMBERSHIPS_READONLY,
        CHAT_READSTATE_READONLY
    );

    private GoogleScopes() {
    }
}
