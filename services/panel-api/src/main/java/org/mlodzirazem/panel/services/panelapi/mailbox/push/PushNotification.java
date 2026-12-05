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

package org.mlodzirazem.panel.services.panelapi.mailbox.push;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;

public record PushNotification(String emailAddress, long historyId) {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public static Optional<PushNotification> decode(String body) {
        try {
            JsonNode data = JSON.readTree(body).path("message").path("data");

            if (!data.isString()) {
                return Optional.empty();
            }

            JsonNode payload = JSON.readTree(new String(Base64.getDecoder().decode(data.asString()), StandardCharsets.UTF_8));
            JsonNode email = payload.path("emailAddress");
            JsonNode history = payload.path("historyId");

            if (!email.isString() || email.asString().isBlank() || !(history.isNumber() || history.isString())) {
                return Optional.empty();
            }

            long historyId = history.isNumber() ? history.longValue() : Long.parseLong(history.asString());

            return Optional.of(new PushNotification(email.asString(), historyId));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    @Override
    public String toString() {
        return "PushNotification[historyId=" + historyId + "]";
    }
}
