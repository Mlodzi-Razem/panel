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

package org.mlodzirazem.panel.services.panelapi.googleauth.impl;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

@ConfigurationProperties("panel.google-oauth")
public record GoogleOAuthProperties(
    @DefaultValue("false") boolean enabled,
    @DefaultValue("") String clientSecret,
    @DefaultValue Map<Integer, String> tokenKeys,
    @DefaultValue("1") int currentKeyVersion,
    @DefaultValue("https://oauth2.googleapis.com/token") String tokenUrl,
    @DefaultValue("https://oauth2.googleapis.com/revoke") String revokeUrl
) {
    public static final int KEY_BYTES = 32;

    public GoogleOAuthProperties {
        clientSecret = clientSecret.strip();
        tokenKeys = Map.copyOf(tokenKeys);
        tokenUrl = tokenUrl.strip();
        revokeUrl = revokeUrl.strip();

        if (enabled) {
            if (clientSecret.isEmpty()) {
                throw new IllegalStateException("panel.google-oauth.client-secret is required when panel.google-oauth.enabled is true");
            }

            if (decodedKeys(tokenKeys).get(currentKeyVersion) == null) {
                throw new IllegalStateException("panel.google-oauth.token-keys must contain the current-key-version");
            }
        }
    }

    public static Map<Integer, byte[]> decodedKeys(Map<Integer, String> encoded) {
        Map<Integer, byte[]> keys = new HashMap<>();

        encoded.forEach((version, value) -> {
            byte[] key;

            try {
                key = Base64.getDecoder().decode(value.strip());
            } catch (IllegalArgumentException e) {
                throw new IllegalStateException("panel.google-oauth.token-keys[" + version + "] is not valid base64");
            }

            if (key.length != KEY_BYTES) {
                throw new IllegalStateException("panel.google-oauth.token-keys[" + version + "] must be 32 bytes");
            }

            keys.put(version, key);
        });

        return keys;
    }
}
