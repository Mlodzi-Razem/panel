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

package org.mlodzirazem.panel.services.panelapi.chatapp;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.fees.Arrears;
import org.mlodzirazem.panel.services.panelapi.fees.ArrearsService;
import org.mlodzirazem.panel.services.panelapi.members.PermissionService;
import org.mlodzirazem.panel.services.panelapi.notifications.CategoryPreference;
import org.mlodzirazem.panel.services.panelapi.notifications.DeliveryMode;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationCategory;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationCenter;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationChannel;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationPage;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationProperties;
import org.mlodzirazem.panel.services.panelapi.notifications.PreferenceChange;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What the Chat app answers. Everything here is READ-ONLY with respect to the association's business: the commands
 * only read (the member's own unread notifications, the counts of open recruitment cases in the districts the member
 * may see, the member's own fee arrears) and the two card actions touch the member's OWN notifications only (mark one
 * as read, mute a category in Chat). There is no way from here to change a recruitment case, a mandate, a fee or any
 * collegial decision: those are made in the Panel. Answers carry counts, titles and links, never a candidate's data, and
 * in a space they are private to the person who asked.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Transactional
@ConditionalOnProperty(name = "panel.chat.events.enabled", havingValue = "true")
class ChatCommands {
    static final String HELP = "Jestem Panel MR. Polecenia (tylko odczyt): /panel - Twoje powiadomienia, "
        + "/sprawy - liczby spraw rekrutacyjnych, /skladki - Twój stan składek. Decyzje podejmujesz w Panelu.";

    private final JdbcClient jdbc;
    private final ChatEventsProperties properties;
    private final NotificationProperties notificationProperties;
    private final NotificationCenter center;
    private final PermissionService permissions;
    private final ArrearsService arrears;

    /** @return the response body of the HTTP Chat app (never null) */
    Map<String, Object> handle(JsonNode event) {
        String type = event.path("type").asString("");

        return switch (type) {
            case "ADDED_TO_SPACE" -> text(HELP, event);
            case "MESSAGE" -> message(event);
            case "CARD_CLICKED" -> cardClicked(event);
            default -> Map.of();
        };
    }

    // --- commands ---------------------------------------------------------------------------------------------------

    private Map<String, Object> message(JsonNode event) {
        JsonNode message = event.path("message");
        String command = command(message);

        if (command == null) {
            return text(HELP, event);
        }

        Long member = member(event);

        if (member == null) {
            return text("Nie rozpoznaję Twojego konta w Panelu. Zaloguj się do Panelu kontem w domenie stowarzyszenia.", event);
        }

        return switch (command) {
            case "panel" -> panel(member, event);
            case "sprawy" -> cases(member, event);
            case "skladki" -> fees(member, event);
            default -> text(HELP, event);
        };
    }

    private @Nullable String command(JsonNode message) {
        JsonNode slash = message.path("slashCommand");

        if (slash.has("commandId")) {
            int id = slash.path("commandId").asInt(-1);

            if (id == properties.commandPanel()) {
                return "panel";
            }
            if (id == properties.commandCases()) {
                return "sprawy";
            }
            if (id == properties.commandFees()) {
                return "skladki";
            }
        }

        String raw = message.path("argumentText").asString(message.path("text").asString("")).strip().toLowerCase(Locale.ROOT);
        String first = raw.startsWith("/") ? raw.substring(1) : raw;
        first = first.split("\\s+", 2)[0];

        return switch (first) {
            case "panel", "powiadomienia" -> "panel";
            case "sprawy" -> "sprawy";
            case "skladki", "składki" -> "skladki";
            default -> null;
        };
    }

    private Map<String, Object> panel(long member, JsonNode event) {
        NotificationPage page = center.list(member, 0, 3, true);

        if (page.unreadCount() == 0) {
            return text("Nie masz nieprzeczytanych powiadomień. " + link("/powiadomienia"), event);
        }

        StringBuilder text = new StringBuilder("Nieprzeczytane powiadomienia: " + page.unreadCount() + "\n");
        List<Map<String, Object>> widgets = new ArrayList<>();

        page.items().forEach(n -> {
            text.append("- ").append(n.title()).append('\n');
            widgets.add(Map.of("textParagraph", Map.of("text", escape(n.title()))));
            widgets.add(Map.of("buttonList", Map.of("buttons", List.of(
                openLink("Otwórz w Panelu", link(n.link())),
                action("Oznacz jako przeczytane", "markRead", "id", Long.toString(n.id())),
                action("Wycisz tę kategorię w Czacie", "muteCategory", "category", n.category().name())))));
        });

        text.append(link("/powiadomienia"));
        Map<String, Object> response = reply(text.toString(), event);
        response.put("cardsV2", List.of(Map.of("cardId", "panel-unread", "card", Map.of(
            "sections", List.of(Map.of("widgets", widgets))))));

        return response;
    }

    private Map<String, Object> cases(long member, JsonNode event) {
        var effective = permissions.of(member);
        Set<Long> districts = new LinkedHashSet<>(effective.districtsWith(PermissionType.RECRUITMENT_READ));
        districts.addAll(effective.districtsWith(PermissionType.RECRUITMENT_MANAGE));

        if (districts.isEmpty()) {
            return text("Nie masz dostępu do spraw rekrutacyjnych.", event);
        }

        Map<String, Long> byStatus = new LinkedHashMap<>();
        jdbc.sql("SELECT status::text, count(*) FROM recruitment_cases WHERE closed_at IS NULL AND anonymized_at IS NULL"
                + " AND district_body_id IN (:districts) GROUP BY status ORDER BY 1")
            .param("districts", List.copyOf(districts))
            .query((rs, i) -> Map.entry(rs.getString(1), rs.getLong(2))).list()
            .forEach(e -> byStatus.put(e.getKey(), e.getValue()));

        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();

        if (total == 0) {
            return text("Nie ma otwartych spraw rekrutacyjnych. " + link("/rekrutacja"), event);
        }

        StringBuilder text = new StringBuilder("Otwarte sprawy rekrutacyjne: " + total + "\n");
        byStatus.forEach((status, count) -> text.append("- ").append(statusLabel(status)).append(": ").append(count).append('\n'));
        text.append(link("/rekrutacja"));

        return text(text.toString(), event);
    }

    private Map<String, Object> fees(long member, JsonNode event) {
        Arrears own = arrears.of(member);

        if (own.overdueDues() == 0) {
            return text("Nie masz zaległości w składkach. " + link("/fees"), event);
        }

        return text("Masz zaległość w składkach: " + own.overdueAmount().toPlainString() + " zł (" + own.overdueDues()
            + " należn.). Szczegóły: " + link("/fees"), event);
    }

    // --- card actions (the member's own notifications only) -------------------------------------------------------

    private Map<String, Object> cardClicked(JsonNode event) {
        Long member = member(event);

        if (member == null) {
            return text("Nie rozpoznaję Twojego konta w Panelu.", event);
        }

        String function = event.path("action").path("actionMethodName")
            .asString(event.path("common").path("invokedFunction").asString(""));
        String id = parameter(event, "id");
        String category = parameter(event, "category");

        try {
            switch (function) {
                case "markRead" -> {
                    center.markRead(member, Long.parseLong(id));

                    return text("Oznaczono jako przeczytane.", event);
                }
                case "muteCategory" -> {
                    NotificationCategory parsed = NotificationCategory.valueOf(category);
                    center.savePreferences(member, List.of(new PreferenceChange(parsed, NotificationChannel.CHAT,
                        DeliveryMode.OFF)));

                    return text("Wyciszono w Czacie: " + parsed.label() + ". Zmienisz to w Panelu: "
                        + link("/powiadomienia/ustawienia"), event);
                }
                default -> {
                    return text(HELP, event);
                }
            }
        } catch (RuntimeException e) {
            log.warn("Chat card action {} failed: {}", function, e.getClass().getSimpleName());

            return text("Nie udało się wykonać akcji.", event);
        }
    }

    private static String parameter(JsonNode event, String key) {
        for (JsonNode parameter : event.path("action").path("parameters")) {
            if (parameter.path("key").asString("").equals(key)) {
                return parameter.path("value").asString("");
            }
        }

        return event.path("common").path("parameters").path(key).asString("");
    }

    // --- helpers ----------------------------------------------------------------------------------------------------

    /** The member of the Workspace user who sent the event; null when the address is not a member of this domain. */
    private @Nullable Long member(JsonNode event) {
        String email = event.path("user").path("email").asString("").strip().toLowerCase(Locale.ROOT);
        int at = email.lastIndexOf('@');

        if (at <= 0 || !email.substring(at + 1).equals(properties.workspaceDomain())) {
            return null;
        }

        return jdbc.sql("SELECT id FROM members WHERE status::text <> 'REMOVED'"
                + " AND (lower(domain_email) = :email OR :email = ANY(domain_email_aliases)) ORDER BY id LIMIT 1")
            .param("email", email).query(Long.class).optional().orElse(null);
    }

    private Map<String, Object> text(String text, JsonNode event) {
        return reply(text, event);
    }

    /** In a space the answer is visible to the asker only ({@code privateMessageViewer}); a direct message is private anyway. */
    private Map<String, Object> reply(String text, JsonNode event) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("text", text);
        JsonNode space = event.path("space");
        String kind = space.path("spaceType").asString(space.path("type").asString(""));
        String userName = event.path("user").path("name").asString("");

        if (!userName.isEmpty() && !(kind.equals("DM") || kind.equals("DIRECT_MESSAGE"))) {
            response.put("privateMessageViewer", Map.of("name", userName));
        }

        return response;
    }

    private String link(String path) {
        return notificationProperties.panelBaseUrl().replaceAll("/+$", "") + path;
    }

    private static Map<String, Object> openLink(String label, String url) {
        return Map.of("text", label, "onClick", Map.of("openLink", Map.of("url", url)));
    }

    private static Map<String, Object> action(String label, String function, String key, String value) {
        return Map.of("text", label, "onClick", Map.of("action", Map.of("function", function,
            "parameters", List.of(Map.of("key", key, "value", value)))));
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String statusLabel(String status) {
        return switch (status) {
            case "NEW" -> "nowe zgłoszenia";
            case "IN_PROGRESS" -> "w kontakcie";
            case "NO_CONTACT" -> "bez kontaktu";
            case "AWAITING_DECLARATION" -> "czekają na deklarację";
            case "DECLARATION_RECEIVED" -> "deklaracja odebrana";
            case "PROBATION" -> "okres wstępny";
            case "PROBATION_EXTENDED" -> "okres wstępny przedłużony";
            case "ZO_RECOMMENDED" -> "po rekomendacji ZO";
            case "ZK_VOTING" -> "głosowanie ZK";
            default -> status.toLowerCase(Locale.ROOT);
        };
    }
}
