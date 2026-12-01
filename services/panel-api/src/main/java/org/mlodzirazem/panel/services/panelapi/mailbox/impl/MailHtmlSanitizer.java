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

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ImageMode;
import org.owasp.html.CssSchema;
import org.owasp.html.ElementPolicy;
import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.regex.Pattern;

final class MailHtmlSanitizer {
    record Result(String html, boolean hasRemoteImages) {
    }

    private static final Set<String> CSS_PROPERTIES = Set.of(
        "background-color", "color", "font", "font-family", "font-size", "font-style", "font-weight",
        "line-height", "letter-spacing", "text-align", "text-decoration", "text-indent", "text-transform",
        "vertical-align", "white-space", "word-break", "margin", "margin-top", "margin-right", "margin-bottom",
        "margin-left", "padding", "padding-top", "padding-right", "padding-bottom", "padding-left", "border",
        "border-top", "border-right", "border-bottom", "border-left", "border-color", "border-style",
        "border-width", "border-collapse", "border-spacing", "border-radius", "width", "height", "max-width",
        "min-width", "max-height", "min-height", "list-style-type", "table-layout", "display");

    private static final CssSchema CSS = CssSchema.withProperties(CSS_PROPERTIES);
    private static final Pattern REMOTE = Pattern.compile("(?i)^\\s*https?://\\S+");
    private static final Pattern CID = Pattern.compile("(?i)^\\s*cid:(.+?)\\s*$");

    private MailHtmlSanitizer() {
    }

    static Result sanitize(
        @Nullable String html,
        ImageMode mode,
        Function<String, @Nullable String> cidResolver,
        Function<String, String> imageUrl
    ) {
        if (html == null || html.isBlank()) {
            return new Result("", false);
        }

        AtomicBoolean remote = new AtomicBoolean();
        ElementPolicy images = (element, attrs) -> {
            String source = null;

            for (int i = 0; i + 1 < attrs.size(); i += 2) {
                if (attrs.get(i).equalsIgnoreCase("src")) {
                    source = attrs.get(i + 1);
                }
            }

            removeAttribute(attrs, "src");
            removeAttribute(attrs, "srcset");

            if (source == null) {
                return "img";
            }

            var cid = CID.matcher(source);

            if (cid.matches()) {
                String target = cidResolver.apply(cid.group(1).strip());

                if (target != null) {
                    attrs.add("src");
                    attrs.add(target);
                }
            } else if (REMOTE.matcher(source).find()) {
                remote.set(true);

                if (mode == ImageMode.SHOW) {
                    attrs.add("src");
                    attrs.add(imageUrl.apply(source.strip()));
                }
            }

            return "img";
        };
        ElementPolicy links = (element, attrs) -> {
            removeAttribute(attrs, "target");
            attrs.add("target");
            attrs.add("_blank");

            return "a";
        };

        PolicyFactory policy = new HtmlPolicyBuilder()
            .allowElements("p", "div", "span", "br", "hr", "b", "strong", "i", "em", "u", "s", "strike", "del", "ins",
                "sub", "sup", "small", "big", "mark", "code", "pre", "tt", "kbd", "samp", "var", "abbr", "cite", "q",
                "blockquote", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "li", "dl", "dt", "dd", "center",
                "font", "table", "thead", "tbody", "tfoot", "tr", "td", "th", "caption", "colgroup", "col",
                "address", "section", "article", "header", "footer", "nav", "aside", "figure", "figcaption", "wbr")
            .allowElements(images, "img")
            .allowElements(links, "a")
            .allowAttributes("src", "alt", "title", "width", "height", "align", "border").onElements("img")
            .allowAttributes("href", "title").onElements("a")
            .allowAttributes("target").matching(Pattern.compile("_blank")).onElements("a")
            .allowAttributes("colspan", "rowspan", "width", "height", "align", "valign", "bgcolor", "border",
                "cellpadding", "cellspacing", "nowrap", "span").onElements("table", "thead", "tbody", "tfoot", "tr",
                "td", "th", "col", "colgroup")
            .allowAttributes("color", "face", "size").onElements("font")
            .allowAttributes("align", "dir", "lang", "title").onElements("p", "div", "span", "h1", "h2", "h3", "h4",
                "h5", "h6", "center", "blockquote", "ul", "ol", "li")
            .allowAttributes("type", "start").onElements("ol", "ul", "li")
            .allowUrlProtocols("http", "https", "mailto")
            .requireRelsOnLinks("noopener", "noreferrer", "nofollow")
            .allowStyling(CSS)
            .toFactory();

        String clean = policy.sanitize(html);

        return new Result(clean, remote.get());
    }

    private static void removeAttribute(List<String> attrs, String name) {
        for (int i = 0; i + 1 < attrs.size(); ) {
            if (attrs.get(i).toLowerCase(Locale.ROOT).equals(name)) {
                attrs.remove(i + 1);
                attrs.remove(i);
            } else {
                i += 2;
            }
        }
    }
}
