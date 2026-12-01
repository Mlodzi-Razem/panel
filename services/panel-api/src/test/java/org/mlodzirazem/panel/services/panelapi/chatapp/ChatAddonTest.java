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

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ChatAddonTest {
    private static final String ENDPOINT = "https://panel.example.org/chat/events";
    private static final String ACCOUNT = "service-1234567890@gcp-sa-gsuiteaddons.iam.gserviceaccount.com";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final KeyPair GOOGLE = keys();

    private final ChatEventsProperties properties = new ChatEventsProperties(true, "1234567890", null, null, null,
        null, null, null, ChatEventsMode.ADDON, ENDPOINT, null);
    private final ChatEventVerifier verifier = new ChatEventVerifier(
        NimbusJwtDecoder.withPublicKey((RSAPublicKey) GOOGLE.getPublic()).build(), properties);
    private final ChatAddonProtocol protocol = new ChatAddonProtocol(ENDPOINT);

    private static KeyPair keys() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);

            return generator.generateKeyPair();
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String token(String issuer, String audience, String email, Object emailVerified) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(issuer).audience(audience)
            .claim("email", email).claim("email_verified", emailVerified)
            .issueTime(Date.from(Instant.now().minusSeconds(10)))
            .expirationTime(Date.from(Instant.now().plusSeconds(300))).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).type(JOSEObjectType.JWT).build(), claims);
        jwt.sign(new RSASSASigner((RSAPrivateKey) GOOGLE.getPrivate()));

        return "Bearer " + jwt.serialize();
    }

    private JsonNode normalized(Object event) throws Exception {
        return protocol.normalize(JSON.readTree(JSON.writeValueAsString(event)));
    }

    @Test
    void derivesTheServiceAccountFromTheProjectNumber() {
        assertThat(properties.addonServiceAccount()).isEqualTo(ACCOUNT);
        assertThat(properties.issuer()).isEqualTo("https://accounts.google.com");
        assertThat(properties.jwksUri()).isEqualTo("https://www.googleapis.com/oauth2/v3/certs");
    }

    @Test
    void acceptsAProperAddonToken() throws Exception {
        assertThat(verifier.verify(token("https://accounts.google.com", ENDPOINT, ACCOUNT, true))).isTrue();
        assertThat(verifier.verify(token("accounts.google.com", ENDPOINT, ACCOUNT, true))).isTrue();
    }

    @Test
    void refusesWrongIssuerAudienceEmailOrUnverifiedEmail() throws Exception {
        assertThat(verifier.verify(token("https://evil.example", ENDPOINT, ACCOUNT, true))).isFalse();
        assertThat(verifier.verify(token("https://accounts.google.com", "https://other.example/chat/events", ACCOUNT, true))).isFalse();
        assertThat(verifier.verify(token("https://accounts.google.com", ENDPOINT, "someone@example.org", true))).isFalse();
        assertThat(verifier.verify(token("https://accounts.google.com", ENDPOINT, ACCOUNT, false))).isFalse();
        assertThat(verifier.verify(null)).isFalse();
    }

    @Test
    void normalizesAMessage() throws Exception {
        JsonNode event = normalized(Map.of(
            "commonEventObject", Map.of("hostApp", "CHAT"),
            "chat", Map.of("user", Map.of("name", "users/1", "email", "a@example.org"),
                "messagePayload", Map.of("message", Map.of("text", "sprawy"), "space", Map.of("name", "spaces/A")))));

        assertThat(event.path("type").asString()).isEqualTo("MESSAGE");
        assertThat(event.path("message").path("text").asString()).isEqualTo("sprawy");
        assertThat(event.path("user").path("email").asString()).isEqualTo("a@example.org");
        assertThat(event.path("space").path("name").asString()).isEqualTo("spaces/A");
    }

    @Test
    void normalizesASlashCommandByIdAndByTextFallback() throws Exception {
        Map<String, Object> withId = Map.of("chat", Map.of("user", Map.of("name", "users/1"),
            "appCommandPayload", Map.of("message", Map.of("text", "/panel", "argumentText", ""),
                "space", Map.of("name", "spaces/A"), "appCommandMetadata", Map.of("appCommandId", 2, "appCommandType", "SLASH_COMMAND"))));
        Map<String, Object> withoutId = Map.of("chat", Map.of("user", Map.of("name", "users/1"),
            "appCommandPayload", Map.of("message", Map.of("text", "/skladki", "argumentText", ""),
                "space", Map.of("name", "spaces/A"))));

        JsonNode byId = normalized(withId);
        JsonNode byText = normalized(withoutId);

        assertThat(byId.path("type").asString()).isEqualTo("MESSAGE");
        assertThat(byId.path("message").path("slashCommand").path("commandId").asInt()).isEqualTo(2);
        assertThat(byText.path("message").path("slashCommand").isMissingNode()).isTrue();
        assertThat(byText.path("message").path("argumentText").asString()).isEqualTo("/skladki");
    }

    @Test
    void normalizesAddedAndRemovedFromSpace() throws Exception {
        JsonNode added = normalized(Map.of("chat", Map.of("user", Map.of("name", "users/1"),
            "addedToSpacePayload", Map.of("space", Map.of("name", "spaces/A"), "interactionAdd", true))));
        JsonNode removed = normalized(Map.of("chat", Map.of("removedFromSpacePayload", Map.of("space", Map.of("name", "spaces/A")))));

        assertThat(added.path("type").asString()).isEqualTo("ADDED_TO_SPACE");
        assertThat(added.path("space").path("name").asString()).isEqualTo("spaces/A");
        assertThat(removed.path("type").asString()).isEqualTo("REMOVED_FROM_SPACE");
    }

    @Test
    void normalizesAButtonClickReadingTheFunctionFromParameters() throws Exception {
        JsonNode click = normalized(Map.of(
            "commonEventObject", Map.of("parameters", Map.of("fn", "markRead", "id", "7")),
            "chat", Map.of("user", Map.of("name", "users/1"),
                "buttonClickedPayload", Map.of("message", Map.of("name", "spaces/A/messages/1"),
                    "space", Map.of("name", "spaces/A"), "isDialogEvent", false))));

        assertThat(click.path("type").asString()).isEqualTo("CARD_CLICKED");
        assertThat(click.path("action").path("actionMethodName").asString()).isEqualTo("markRead");
        assertThat(click.path("common").path("parameters").path("id").asString()).isEqualTo("7");
    }

    @Test
    void wrapsTheMessageAndRewritesActionsToTheEndpoint() throws Exception {
        Map<String, Object> button = Map.of("text", "Oznacz", "onClick", Map.of("action", Map.of("function", "markRead",
            "parameters", List.of(Map.of("key", "id", "value", "7")))));
        Map<String, Object> reply = Map.of("text", "hej", "cardsV2", List.of(Map.of("cardId", "c", "card", Map.of(
            "sections", List.of(Map.of("widgets", List.of(Map.of("buttonList", Map.of("buttons", List.of(button))))))))));

        JsonNode json = JSON.readTree(JSON.writeValueAsString(protocol.wrap(reply)));
        JsonNode message = json.path("hostAppDataAction").path("chatDataAction").path("createMessageAction").path("message");
        JsonNode action = message.path("cardsV2").get(0).path("card").path("sections").get(0).path("widgets").get(0)
            .path("buttonList").path("buttons").get(0).path("onClick").path("action");

        assertThat(message.path("text").asString()).isEqualTo("hej");
        assertThat(action.path("function").asString()).isEqualTo(ENDPOINT);
        assertThat(action.path("parameters").size()).isEqualTo(2);
        assertThat(action.path("parameters").get(1).path("key").asString()).isEqualTo("fn");
        assertThat(action.path("parameters").get(1).path("value").asString()).isEqualTo("markRead");
        assertThat(protocol.wrap(Map.of())).isEmpty();
    }
}
