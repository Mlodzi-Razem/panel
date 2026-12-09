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

package org.mlodzirazem.panel.services.panelapi.chatclient.impl;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.AttachmentView;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.MessageView;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.QuotedMessage;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.ReactionSummary;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.Sender;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.SpaceType;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

final class ChatMessageParser {
    private ChatMessageParser() {
    }

    static MessageView message(JsonNode node, boolean mine) {
        JsonNode sender = node.path("sender");
        String text = node.path("text").asString("");
        String formatted = node.path("formattedText").asString("");

        return new MessageView(
            node.path("name").asString(""),
            new Sender(sender.path("name").asString(""), sender.path("displayName").asString(""),
                sender.path("type").asString("HUMAN")),
            text,
            formatted.isEmpty() ? text : formatted,
            optional(node.path("createTime").asString("")),
            optional(node.path("lastUpdateTime").asString("")),
            node.path("thread").path("name").asString(""),
            node.path("threadReply").asBoolean(false),
            mine,
            quoted(node.path("quotedMessageMetadata")),
            attachments(node),
            reactions(node.path("emojiReactionSummaries"))
        );
    }

    static String senderEmail(JsonNode node) {
        return node.path("sender").path("email").asString("");
    }

    static String senderName(JsonNode node) {
        return node.path("sender").path("name").asString("");
    }

    static SpaceType spaceType(JsonNode space) {
        String type = space.path("spaceType").asString("");

        if (type.isEmpty()) {
            type = space.path("type").asString("");
        }

        return switch (type) {
            case "DIRECT_MESSAGE", "DM" -> SpaceType.DIRECT_MESSAGE;
            case "GROUP_CHAT" -> SpaceType.GROUP_CHAT;
            default -> SpaceType.SPACE;
        };
    }

    static @Nullable String optional(String value) {
        return value.isEmpty() ? null : value;
    }

    private static @Nullable QuotedMessage quoted(JsonNode meta) {
        String name = meta.path("name").asString("");

        if (name.isEmpty()) {
            return null;
        }

        JsonNode snapshot = meta.path("quotedMessageSnapshot");

        return new QuotedMessage(name, snapshot.path("sender").asString(""), snapshot.path("text").asString(""));
    }

    private static List<AttachmentView> attachments(JsonNode node) {
        JsonNode list = node.path("attachment").isArray() ? node.path("attachment") : node.path("attachments");
        List<AttachmentView> out = new ArrayList<>();

        for (JsonNode item : list) {
            String name = item.path("name").asString("");

            if (!name.isEmpty()) {
                out.add(new AttachmentView(name, item.path("contentName").asString(""),
                    item.path("contentType").asString("application/octet-stream")));
            }
        }

        return out;
    }

    private static List<ReactionSummary> reactions(JsonNode list) {
        List<ReactionSummary> out = new ArrayList<>();

        for (JsonNode item : list) {
            String emoji = item.path("emoji").path("unicode").asString("");

            if (!emoji.isEmpty()) {
                out.add(new ReactionSummary(emoji, item.path("reactionCount").asInt(0), false));
            }
        }

        return out;
    }
}
