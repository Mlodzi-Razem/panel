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

/**
 * A Google call failed; the message is a short code (no response bodies, no personal data). {@code gone} means the
 * source of truth answered 403/404/410: the space is deleted or the app lost access (the Panel then marks the
 * binding MISSING); every other failure (timeouts, 5xx, token problems) is only "unavailable" and changes no state.
 */
public class CommunityBackendException extends RuntimeException {
    private final boolean gone;

    public CommunityBackendException(String code, Throwable cause) {
        super(code, cause);
        this.gone = false;
    }

    public CommunityBackendException(String code) {
        this(code, false);
    }

    public CommunityBackendException(String code, boolean gone) {
        super(code);
        this.gone = gone;
    }

    public String code() {
        return getMessage();
    }

    public boolean isGone() {
        return gone;
    }
}
