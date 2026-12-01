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

package org.mlodzirazem.panel.services.panelapi.mail.impl;

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailMessage;

import static org.assertj.core.api.Assertions.assertThat;

class GmailMimeAlternativeTest {
    private static final MailMessage TEXT_ONLY = new MailMessage("a@example.org", "Temat", "Treść", "test", null);

    @Test
    void aMessageWithoutHtmlStaysASinglePlainTextPart() {
        String mime = GmailMailSender.mime("panel@mlodzirazem.org", TEXT_ONLY);

        assertThat(mime).contains("Content-Type: text/plain; charset=UTF-8").doesNotContain("multipart");
    }

    @Test
    void aMessageWithHtmlIsMultipartAlternativeWithBothParts() {
        String mime = GmailMailSender.mime("panel@mlodzirazem.org", TEXT_ONLY.withHtml("<p>Treść</p>"));

        assertThat(mime).contains("Content-Type: multipart/alternative; boundary=\"")
            .contains("Content-Type: text/plain; charset=UTF-8")
            .contains("Content-Type: text/html; charset=UTF-8");
        String boundary = mime.substring(mime.indexOf("boundary=\"") + 10, mime.indexOf('"', mime.indexOf("boundary=\"") + 10));
        assertThat(mime).contains("--" + boundary + "\r\n").endsWith("--" + boundary + "--\r\n");
        assertThat(mime.chars().allMatch(c -> c < 0x80)).isTrue();
    }
}
