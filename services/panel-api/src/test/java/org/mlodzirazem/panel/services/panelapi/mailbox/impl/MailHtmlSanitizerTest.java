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

package org.mlodzirazem.panel.services.panelapi.mailbox.impl;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ImageMode;

import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class MailHtmlSanitizerTest {
    private static final Pattern HANDLER = Pattern.compile("(?i)\\son[a-z]+\\s*=");

    private static MailHtmlSanitizer.Result run(String html, ImageMode mode) {
        MailHtmlSanitizer.Result raw = MailHtmlSanitizer.sanitize(html, mode,
            cid -> cid.equals("logo@x") ? "/mailbox/messages/m1/attachments/a1" : null, url -> "/mailbox/image?u=" + url);

        return new MailHtmlSanitizer.Result(raw.html().replace("&#61;", "=").replace("&#43;", "+").replace("&#64;", "@")
            .replace("&amp;", "&"), raw.hasRemoteImages());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<script>alert(1)</script>",
        "<img src=x onerror=alert(1)>",
        "<svg onload=alert(1)><circle/></svg>",
        "<a href=\"javascript:alert(1)\">x</a>",
        "<a href=\"  JaVaScRiPt:alert(1)\">x</a>",
        "<a href=\"vbscript:msgbox(1)\">x</a>",
        "<a href=\"data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==\">x</a>",
        "<iframe src=\"https://evil.example\"></iframe>",
        "<iframe srcdoc=\"<script>alert(1)</script>\"></iframe>",
        "<object data=\"https://evil.example/x.swf\"></object>",
        "<embed src=\"https://evil.example/x.swf\">",
        "<form action=\"https://evil.example\"><input name=p><button>go</button></form>",
        "<base href=\"https://evil.example/\">",
        "<meta http-equiv=\"refresh\" content=\"0;url=https://evil.example\">",
        "<link rel=\"stylesheet\" href=\"https://evil.example/x.css\">",
        "<style>body{background:url(https://evil.example/x)}</style>",
        "<div style=\"background:url(https://evil.example/x)\">x</div>",
        "<div style=\"width:expression(alert(1))\">x</div>",
        "<div style=\"position:fixed;top:0;left:0;width:100%;height:100%\">x</div>",
        "<body onload=alert(1)>x</body>",
        "<p onclick=\"alert(1)\">x</p>",
        "<img src=\"javascript:alert(1)\">",
        "<img src=\"data:image/svg+xml;base64,PHN2ZyBvbmxvYWQ9YWxlcnQoMSk+\">",
        "<math><mtext><table><mglyph><style><img src=x onerror=alert(1)>",
        "<a href=\"//evil.example\" target=\"_top\">x</a>",
        "<video src=x onerror=alert(1)></video>",
        "<details open ontoggle=alert(1)>x</details>",
        "<scr<script>ipt>alert(1)</scr</script>ipt>"
    })
    void xssVectorsAreNeutralised(String vector) {
        for (ImageMode mode : ImageMode.values()) {
            String out = run(vector, mode).html().toLowerCase();

            assertThat(out).doesNotContain("<script", "<iframe", "<object", "<embed", "<form", "<base", "<meta",
                "<link", "<style", "<svg", "<video", "javascript:", "vbscript:", "data:text/html", "data:image",
                "expression(", "url(", "position", "evil.example/x");
            assertThat(HANDLER.matcher(out).find()).as(out).isFalse();
            assertThat(out).doesNotContain("target=\"_top\"");
        }
    }

    @Test
    void linksOpenInANewContextWithoutOpener() {
        String out = run("<a href=\"https://example.org/x\">go</a><a href=\"mailto:a@example.org\">m</a>", ImageMode.HIDE).html();

        assertThat(out).contains("href=\"https://example.org/x\"").contains("target=\"_blank\"")
            .contains("noopener").contains("noreferrer").contains("nofollow").contains("mailto:a@example.org");
    }

    @Test
    void formattingAndTablesSurvive() {
        String out = run("<table><tr><td style=\"color:red\"><b>x</b> <i>y</i></td></tr></table>", ImageMode.HIDE).html();

        assertThat(out).contains("<table>").contains("<td").contains("color:red").contains("<b>x</b>");
    }

    @Test
    void remoteImagesAreBlockedUntilRequested() {
        MailHtmlSanitizer.Result hidden = run("<img src=\"https://tracker.example/p.gif\" alt=\"a\">", ImageMode.HIDE);

        assertThat(hidden.hasRemoteImages()).isTrue();
        assertThat(hidden.html()).doesNotContain("tracker.example").doesNotContain("src=");

        MailHtmlSanitizer.Result shown = run("<img src=\"https://tracker.example/p.gif\" alt=\"a\">", ImageMode.SHOW);

        assertThat(shown.hasRemoteImages()).isTrue();
        assertThat(shown.html()).contains("src=\"/mailbox/image?u=https://tracker.example/p.gif\"");
    }

    @Test
    void contentIdImagesPointToTheInlineAttachment() {
        MailHtmlSanitizer.Result result = run("<img src=\"cid:logo@x\"><img src=\"cid:missing\">", ImageMode.HIDE);

        assertThat(result.hasRemoteImages()).isFalse();
        assertThat(result.html()).contains("src=\"/mailbox/messages/m1/attachments/a1\"").doesNotContain("cid:");
    }

    @Test
    void emptyInputGivesEmptyOutput() {
        assertThat(run("", ImageMode.HIDE).html()).isEmpty();
        assertThat(run(null, ImageMode.HIDE).html()).isEmpty();
    }
}
