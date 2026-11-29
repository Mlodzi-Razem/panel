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

import java.util.Arrays;
import java.util.Optional;

/** The kind of a community post, coded in the first line of the Chat message as {@code [Label]}. */
public enum PostKind {
    DISCUSSION("Dyskusja"),
    QUESTION("Pytanie"),
    POLL("Ankieta"),
    PRAISE("Pochwała"),
    ANNOUNCEMENT("Ogłoszenie");

    private final String label;

    PostKind(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    static Optional<PostKind> byLabel(String label) {
        return Arrays.stream(values()).filter(k -> k.label.equalsIgnoreCase(label)).findFirst();
    }

    /** Kinds a member may start from the Panel (announcements are posted by moderators in Chat). */
    public boolean composable() {
        return this != ANNOUNCEMENT;
    }
}
