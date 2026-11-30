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

package org.mlodzirazem.panel.services.panelapi.bodysync;

/**
 * Google Chat space managers of an organ. Members of a space follow the group that is added to the space, so the
 * membership needs no work here; the managers are per person (set with the Chat API, {@code useAdminAccess}) and
 * have to be reconciled one by one. No implementation exists yet: {@link DisabledSpaceManagerPort} is the default and
 * a real one replaces it as a bean (behind its own flag) once the Chat admin scope is delegated.
 */
public interface SpaceManagerPort {
    boolean enabled();

    /** Makes the managers of the organ's spaces match its coordinators; only called when {@link #enabled()}. */
    void reconcile(long bodyId);
}
