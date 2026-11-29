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

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code panel.community.*}: the Google Chat provider, the Google Calendar and the archive. Everything is off by
 * default; the credentials are a service account key file mounted from a secret (the path is configuration, the key
 * is never in the repository). Which Chat space stands for which community is data (chat_channel_bindings), not
 * configuration.
 *
 * <ul>
 *     <li>{@code chat-mode} / {@code calendar-mode} - {@code disabled} (default), {@code demo} or {@code google}.</li>
 *     <li>{@code community-code} - the community whose binding is "Kawiarnia Centralna" (default KAWIARNIA).</li>
 *     <li>{@code space-url-template} - link opening a space; placeholder {@code {space}} (space id).</li>
 *     <li>{@code thread-url-template} - link to a thread, placeholders {@code {space}} and {@code {thread}}; default
 *     is the link to the space (Chat has no documented stable thread link).</li>
 *     <li>{@code calendar-id} - Google Calendar id.</li>
 *     <li>{@code credentials-file} - service account JSON key.</li>
 *     <li>{@code delegated-user} - optional: with domain-wide delegation, act as this Workspace user.</li>
 *     <li>{@code history-import-enabled} - allows the admin "import history" task (default false).</li>
 *     <li>{@code archive-retention-days} - messages older than this are purged from the archive nightly; 0 (default)
 *     keeps them without limit.</li>
 * </ul>
 */
@ConfigurationProperties("panel.community")
public record CommunityProperties(
    @Nullable String chatMode,
    @Nullable String calendarMode,
    @Nullable String spaceUrlTemplate,
    @Nullable String threadUrlTemplate,
    @Nullable String calendarId,
    @Nullable String credentialsFile,
    @Nullable String delegatedUser,
    @Nullable String communityCode,
    boolean historyImportEnabled,
    int archiveRetentionDays
) {
    public static final String DEFAULT_SPACE_URL = "https://mail.google.com/chat/u/0/#chat/space/{space}";
    public static final String DEFAULT_COMMUNITY_CODE = "KAWIARNIA";

    public ChatMode chat() {
        return ChatMode.parse(chatMode);
    }

    public ChatMode calendar() {
        return ChatMode.parse(calendarMode);
    }

    public String community() {
        return communityCode == null || communityCode.isBlank() ? DEFAULT_COMMUNITY_CODE : communityCode.strip();
    }

    /** The space id without the {@code spaces/} prefix. */
    public static String spaceId(String spaceName) {
        return spaceName.startsWith("spaces/") ? spaceName.substring("spaces/".length()) : spaceName;
    }

    public String spaceUrl(String spaceName) {
        String template = spaceUrlTemplate == null || spaceUrlTemplate.isBlank() ? DEFAULT_SPACE_URL : spaceUrlTemplate.strip();

        return template.replace("{space}", spaceId(spaceName));
    }

    public String threadUrl(String spaceName, String threadName) {
        String thread = threadName.substring(threadName.lastIndexOf('/') + 1);

        if (threadUrlTemplate == null || threadUrlTemplate.isBlank()) {
            return spaceUrl(spaceName);
        }

        return threadUrlTemplate.replace("{space}", spaceId(spaceName)).replace("{thread}", thread);
    }
}
