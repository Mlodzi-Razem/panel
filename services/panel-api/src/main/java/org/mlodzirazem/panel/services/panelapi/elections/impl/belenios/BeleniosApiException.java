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
package org.mlodzirazem.panel.services.panelapi.elections.impl.belenios;

import org.jspecify.annotations.Nullable;

public class BeleniosApiException extends RuntimeException {
    public static final int STATUS_UNREACHABLE = 0;
    public static final int STATUS_MALFORMED = -1;

    private final int status;
    private final @Nullable String errorCode;

    public BeleniosApiException(String operation, int status, @Nullable String errorCode) {
        super("Belenios call " + operation + " failed with status " + status
            + (errorCode == null ? "" : " (" + errorCode + ")"));
        this.status = status;
        this.errorCode = errorCode;
    }

    public int status() {
        return status;
    }

    public @Nullable String errorCode() {
        return errorCode;
    }
}
