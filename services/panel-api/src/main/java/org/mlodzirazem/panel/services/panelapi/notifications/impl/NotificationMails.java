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

package org.mlodzirazem.panel.services.panelapi.notifications.impl;

import org.mlodzirazem.panel.services.panelapi.mail.api.MailMessage;

import java.util.List;

/**
 * The e-mail of a notification, as plain text and as HTML. Both carry only titles (no personal data), a link to the Panel
 * and a footer that leads to the preferences. Titles are HTML-escaped.
 */
final class NotificationMails {
    static final String PURPOSE = "notification";

    /** One line of a mail: a title and the absolute link to the Panel. */
    record Item(String title, String url) {
    }

    private NotificationMails() {
    }

    static MailMessage instant(String recipient, long notificationId, Item item, String settingsUrl) {
        String text = item.title() + "\n\nOtwórz w Panelu: " + item.url() + "\n\n" + footerText(settingsUrl);
        String html = page("<p style=\"font-size:16px\">" + escape(item.title()) + "</p>"
            + button(item.url()), settingsUrl);

        return new MailMessage(recipient, "Panel MR: " + item.title(), text, PURPOSE, "notification:" + notificationId)
            .withHtml(html);
    }

    static MailMessage digest(String recipient, String reference, List<Item> items, String settingsUrl) {
        StringBuilder text = new StringBuilder("Dzień dobry,\n\nod ostatniego zestawienia: " + items.size() + ".\n\n");
        StringBuilder list = new StringBuilder("<p>Dzień dobry,</p><p>od ostatniego zestawienia: <strong>" + items.size()
            + "</strong>.</p><ul>");

        for (Item item : items) {
            text.append("- ").append(item.title()).append("\n  ").append(item.url()).append('\n');
            list.append("<li><a href=\"").append(escape(item.url())).append("\">").append(escape(item.title()))
                .append("</a></li>");
        }

        list.append("</ul>");
        text.append('\n').append(footerText(settingsUrl));

        return new MailMessage(recipient, "Panel MR: podsumowanie powiadomień (" + items.size() + ")", text.toString(),
            PURPOSE, reference).withHtml(page(list.toString(), settingsUrl));
    }

    private static String footerText(String settingsUrl) {
        return "Wiadomość nie zawiera danych osobowych; szczegóły zobaczysz w Panelu po zalogowaniu.\n"
            + "Zmień ustawienia powiadomień: " + settingsUrl + "\n";
    }

    private static String button(String url) {
        return "<p><a href=\"" + escape(url) + "\" style=\"display:inline-block;padding:10px 18px;background:#d6001c;"
            + "color:#ffffff;text-decoration:none;border-radius:6px\">Otwórz w Panelu</a></p>";
    }

    private static String page(String body, String settingsUrl) {
        return "<!doctype html><html lang=\"pl\"><body style=\"font-family:Arial,Helvetica,sans-serif;color:#222\">"
            + body + "<p style=\"font-size:12px;color:#666\">Wiadomość nie zawiera danych osobowych; szczegóły zobaczysz w Panelu "
            + "po zalogowaniu. <a href=\"" + escape(settingsUrl) + "\">Zmień ustawienia powiadomień</a>.</p></body></html>";
    }

    static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
