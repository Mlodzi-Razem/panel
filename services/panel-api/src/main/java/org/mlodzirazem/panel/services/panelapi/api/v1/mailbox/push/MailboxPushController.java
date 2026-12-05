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

package org.mlodzirazem.panel.services.panelapi.api.v1.mailbox.push;

import lombok.RequiredArgsConstructor;
import org.mlodzirazem.panel.services.panelapi.mailbox.push.MailboxPushHandler;
import org.mlodzirazem.panel.services.panelapi.mailbox.push.PubSubPushVerifier;
import org.mlodzirazem.panel.services.panelapi.mailbox.push.PushNotification;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/mailbox")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "panel.mailbox.push.enabled", havingValue = "true")
class MailboxPushController {
    private final PubSubPushVerifier verifier;
    private final MailboxPushHandler handler;

    @PostMapping(path = "/push", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Object> push(@RequestHeader(value = "Authorization", required = false) String authorization,
                                @RequestBody String body) {
        if (!verifier.verify(authorization)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("status", 401, "error", "Unauthorized"));
        }

        Optional<PushNotification> notification = PushNotification.decode(body);

        if (notification.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("status", 400, "error", "Bad Request"));
        }

        handler.handle(notification.get());

        return ResponseEntity.noContent().build();
    }
}
