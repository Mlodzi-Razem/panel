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

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
@RestController
@RequestMapping("/chat")
@ConditionalOnProperty(name = "panel.chat.events.enabled", havingValue = "true")
class ChatEventsController {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ChatEventVerifier verifier;
    private final ChatCommands commands;
    private final ChatAddonProtocol addon;

    ChatEventsController(ChatEventVerifier verifier, ChatCommands commands, ChatEventsProperties properties) {
        this.verifier = verifier;
        this.commands = commands;
        this.addon = properties.mode() == ChatEventsMode.ADDON ? new ChatAddonProtocol(properties.endpointUrl()) : null;
    }

    @PostMapping(path = "/events", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Object> events(@RequestHeader(value = "Authorization", required = false) String authorization,
                                  @RequestBody String body) {
        if (!verifier.verify(authorization)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(java.util.Map.of("status", 401, "error", "Unauthorized"));
        }

        JsonNode event;

        try {
            event = JSON.readTree(body);
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(java.util.Map.of("status", 400, "error", "Bad Request"));
        }

        try {
            return ResponseEntity.ok(addon == null
                ? commands.handle(event) : addon.wrap(commands.handle(addon.normalize(event))));
        } catch (RuntimeException e) {
            log.warn("Chat event failed: {}", e.getClass().getSimpleName());
            java.util.Map<String, Object> fallback = java.util.Map.of("text", "Panel jest chwilowo niedostępny. Spróbuj za chwilę.");

            return ResponseEntity.ok(addon == null ? fallback : addon.wrap(fallback));
        }
    }
}
