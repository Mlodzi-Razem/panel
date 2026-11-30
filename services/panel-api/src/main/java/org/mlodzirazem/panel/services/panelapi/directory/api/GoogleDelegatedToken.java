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

package org.mlodzirazem.panel.services.panelapi.directory.api;

/**
 * Delegated access to Google APIs for the Panel service account (domain-wide delegation, JWT bearer grant): a token
 * that acts as one Workspace user for one scope. Shared with the Directory adapter's key material, so the service
 * account and its secret are configured once ({@code panel.google.directory.service-account-email} /
 * {@code private-key}); the Directory {@code enabled} flag does not gate it.
 */
public interface GoogleDelegatedToken {
    /**
     * Service account and key are configured. Without it {@link #bearer} must not be called.
     */
    boolean configured();

    /**
     * A valid access token acting as {@code subject} for {@code scope}, cached until shortly before it expires.
     *
     * @throws IllegalStateException when the token cannot be obtained (the message carries a code only)
     */
    String bearer(String subject, String scope);
}
