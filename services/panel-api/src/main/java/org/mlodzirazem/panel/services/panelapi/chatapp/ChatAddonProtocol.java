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

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class ChatAddonProtocol {
    static final String FUNCTION_PARAMETER = "fn";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final String endpointUrl;

    ChatAddonProtocol(String endpointUrl) {
        this.endpointUrl = endpointUrl;
    }

    ObjectNode normalize(JsonNode event) {
        JsonNode chat = event.path("chat");
        ObjectNode out = JSON.createObjectNode();
        copy(out, "user", chat.path("user"));
        copy(out, "common", event.path("commonEventObject"));

        JsonNode messagePayload = chat.path("messagePayload");
        JsonNode commandPayload = chat.path("appCommandPayload");
        JsonNode added = chat.path("addedToSpacePayload");
        JsonNode removed = chat.path("removedFromSpacePayload");
        JsonNode click = chat.path("buttonClickedPayload");

        if (!messagePayload.isMissingNode()) {
            out.put("type", "MESSAGE");
            copy(out, "message", messagePayload.path("message"));
            copy(out, "space", messagePayload.path("space"));
        } else if (!commandPayload.isMissingNode()) {
            out.put("type", "MESSAGE");
            copy(out, "space", commandPayload.path("space"));
            out.set("message", commandMessage(commandPayload));
        } else if (!added.isMissingNode()) {
            out.put("type", "ADDED_TO_SPACE");
            copy(out, "space", added.path("space"));
        } else if (!removed.isMissingNode()) {
            out.put("type", "REMOVED_FROM_SPACE");
            copy(out, "space", removed.path("space"));
        } else if (!click.isMissingNode()) {
            out.put("type", "CARD_CLICKED");
            copy(out, "message", click.path("message"));
            copy(out, "space", click.path("space"));
            out.putObject("action").put("actionMethodName",
                event.path("commonEventObject").path("parameters").path(FUNCTION_PARAMETER).asString(""));
        }

        return out;
    }

    private static ObjectNode commandMessage(JsonNode payload) {
        JsonNode source = payload.path("message");
        ObjectNode message = source.isObject() ? ((ObjectNode) source).deepCopy() : JSON.createObjectNode();
        JsonNode metadata = payload.path("appCommandMetadata");
        JsonNode id = metadata.has("appCommandId") ? metadata.path("appCommandId") : metadata.path("commandId");
        int parsed = id.asInt(-1);

        if (parsed >= 0 && !id.isMissingNode() && !id.isNull()) {
            message.putObject("slashCommand").put("commandId", parsed);
        } else {
            message.put("argumentText", message.path("text").asString(""));
        }

        return message;
    }

    private static void copy(ObjectNode target, String name, JsonNode value) {
        if (!value.isMissingNode() && !value.isNull()) {
            target.set(name, value);
        }
    }

    Map<String, Object> wrap(Map<String, Object> classic) {
        if (classic.isEmpty()) {
            return classic;
        }

        Map<String, Object> message = asMap(rewrite(classic));

        return Map.of("hostAppDataAction", Map.of("chatDataAction", Map.of("createMessageAction", Map.of("message", message))));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private Object rewrite(Object node) {
        if (node instanceof Map<?, ?> map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            map.forEach((k, v) -> copy.put(k.toString(), rewrite(v)));

            if (copy.get("action") instanceof Map<?, ?> action && action.get("function") instanceof String function) {
                Map<String, Object> rewritten = new LinkedHashMap<>((Map<String, Object>) action);
                List<Object> parameters = new ArrayList<>();

                if (action.get("parameters") instanceof List<?> existing) {
                    parameters.addAll(existing);
                }

                parameters.add(Map.of("key", FUNCTION_PARAMETER, "value", function));
                rewritten.put("function", endpointUrl);
                rewritten.put("parameters", parameters);
                copy.put("action", rewritten);
            }

            return copy;
        }

        if (node instanceof List<?> list) {
            return list.stream().map(this::rewrite).toList();
        }

        return node;
    }
}
