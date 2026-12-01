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
