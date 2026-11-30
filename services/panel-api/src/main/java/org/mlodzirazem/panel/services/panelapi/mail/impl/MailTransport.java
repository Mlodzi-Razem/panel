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

package org.mlodzirazem.panel.services.panelapi.mail.impl;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailMessage;

/**
 * The outbound channel of {@link DefaultTransactionalMail}: Microsoft Graph or Gmail, chosen by
 * {@code panel.mail.provider}. An implementation never throws for a delivery problem; it answers with a short error
 * code that carries no address, subject or body.
 */
interface MailTransport {
    /**
     * @param sent      the provider accepted the message
     * @param errorCode a provider error code, or {@code HTTP_<status>} / {@code UNREACHABLE} / {@code TOKEN_FAILED};
     *                  null when sent
     */
    record Result(boolean sent, @Nullable String errorCode) {
        static final Result SENT = new Result(true, null);
    }

    /**
     * The provider credentials are present; false makes the mail service report the mail as disabled.
     */
    boolean configured();

    Result send(String sender, MailMessage message);
}
