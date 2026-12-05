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

package org.mlodzirazem.panel.services.panelapi.chatclient;

import lombok.Getter;

@Getter
public class ChatClientException extends RuntimeException {
    public enum Kind {
        GRANT_REQUIRED,
        THROTTLED,
        NOT_FOUND,
        INVALID,
        FORBIDDEN,
        TOO_LARGE,
        UPSTREAM
    }

    private final transient Kind kind;
    private final String code;

    public ChatClientException(Kind kind, String code, String message) {
        super(message);
        this.kind = kind;
        this.code = code;
    }

    public static ChatClientException grantRequired() {
        return new ChatClientException(Kind.GRANT_REQUIRED, "GOOGLE_GRANT_REQUIRED", "The Google account is not connected");
    }

    public static ChatClientException invalid(String code, String message) {
        return new ChatClientException(Kind.INVALID, code, message);
    }

    public static ChatClientException notFound() {
        return new ChatClientException(Kind.NOT_FOUND, "CHAT_NOT_FOUND", "The item does not exist");
    }

    public static ChatClientException throttled() {
        return new ChatClientException(Kind.THROTTLED, "CHAT_THROTTLED", "Google rate limit reached");
    }

    public static ChatClientException upstream() {
        return new ChatClientException(Kind.UPSTREAM, "CHAT_UPSTREAM", "Google is not reachable");
    }
}
