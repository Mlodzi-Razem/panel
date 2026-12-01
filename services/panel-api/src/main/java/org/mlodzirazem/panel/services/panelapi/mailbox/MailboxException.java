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

package org.mlodzirazem.panel.services.panelapi.mailbox;

import lombok.Getter;

@Getter
public class MailboxException extends RuntimeException {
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

    public MailboxException(Kind kind, String code, String message) {
        super(message);
        this.kind = kind;
        this.code = code;
    }

    public static MailboxException grantRequired() {
        return new MailboxException(Kind.GRANT_REQUIRED, "GOOGLE_GRANT_REQUIRED", "The Google account is not connected");
    }

    public static MailboxException invalid(String code, String message) {
        return new MailboxException(Kind.INVALID, code, message);
    }
}
