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

public class GoogleDirectoryException extends RuntimeException {
    public enum Code {
        DISABLED,
        WRITES_DISABLED,
        NOT_CONFIGURED,
        TOKEN_FAILED,
        KEY_UNREADABLE,
        FEDERATION_FAILED,
        INVALID_KEY,
        REJECTED,
        FORBIDDEN,
        NOT_FOUND,
        UNAVAILABLE,
        MEMBER_NUMBER_CONFLICT,
        ALREADY_EXISTS,
        TOO_MANY_PAGES
    }

    private final Code code;

    public GoogleDirectoryException(Code code) {
        super("Google Directory: " + code);
        this.code = code;
    }

    public Code code() {
        return code;
    }
}
