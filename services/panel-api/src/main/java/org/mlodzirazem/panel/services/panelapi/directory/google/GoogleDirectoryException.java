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

/**
 * A failed Directory call. It carries only a {@link Code}: Google's error text quotes addresses and, for a token
 * request, parts of the request, so no response body, header or cause ever leaves the adapter (W5, SEC-51).
 */
public class GoogleDirectoryException extends RuntimeException {
    public enum Code {
        /** {@code panel.google.directory.enabled} is off. */
        DISABLED,
        /** A write was attempted while {@code write-enabled} is off. */
        WRITES_DISABLED,
        /** Service account, key or delegated admin are not configured. */
        NOT_CONFIGURED,
        /** The token endpoint refused the assertion or could not be reached. */
        TOKEN_FAILED,
        /** The configured private key is not a readable PKCS#8 PEM key. */
        KEY_UNREADABLE,
        /** Workload identity: the pod token is unreadable, or STS or IAM Credentials signJwt refused or failed. */
        FEDERATION_FAILED,
        /** A user or group key that is neither an address of the domain nor a numeric id. */
        INVALID_KEY,
        /** 400/409: the request was refused (duplicate alias, member already present, ...). */
        REJECTED,
        /** 401/403: the delegation or the scopes are not granted in the Admin console. */
        FORBIDDEN,
        /** 404 where the object was required. */
        NOT_FOUND,
        /** 429/5xx or no connection. */
        UNAVAILABLE,
        /** The organization ID already holds another member number; it is never overwritten silently. */
        MEMBER_NUMBER_CONFLICT,
        /** A paginated list exceeded the page limit. */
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
