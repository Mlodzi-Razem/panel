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

package org.mlodzirazem.panel.services.panelapi.mail.api;

import org.jspecify.annotations.Nullable;

public record MailMessage(
    String recipient,
    String subject,
    String textBody,
    String purpose,
    @Nullable String reference,
    @Nullable String replyTo,
    @Nullable String htmlBody
) {
    public MailMessage(String recipient, String subject, String textBody, String purpose, @Nullable String reference) {
        this(recipient, subject, textBody, purpose, reference, null, null);
    }

    public MailMessage(String recipient, String subject, String textBody, String purpose, @Nullable String reference,
                       @Nullable String replyTo) {
        this(recipient, subject, textBody, purpose, reference, replyTo, null);
    }

    public MailMessage withHtml(String html) {
        return new MailMessage(recipient, subject, textBody, purpose, reference, replyTo, html);
    }

    @Override
    public String toString() {
        return "MailMessage[purpose=" + purpose + ", reference=" + reference + ']';
    }
}
