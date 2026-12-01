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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.notifications.Audience;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationCenter;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationKind;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationPublisher;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationRequest;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The Chat events endpoint over HTTP with the real security chains: a token Google did not sign for this app is a 401
 * and nothing is read; the commands only read; the card actions touch only the asker's own notifications.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
        "management.server.port=0",
        "spring.config.import=file:src/main/resources/application.yml",
        // application.yml registers the SpringApplication admin MBean; a second cached context in the same JVM
        // (ServiceAuthenticationTest imports the same file) would collide on its name
        "spring.application.admin.enabled=false",
        "panel.chat.events.enabled=true",
        "panel.chat.events.audience=1234567890",
        "panel.chat.events.workspace-domain=example.org",
        "panel.notifications.panel-base-url=https://panel.example.org"
    }
)
@PostgresTest
class ChatEventsApiTest extends DomainTestSupport {
    private static final String AUDIENCE = "1234567890";
    private static final String ISSUER = "chat@system.gserviceaccount.com";
    private static final KeyPair GOOGLE = keys();
    private static final KeyPair STRANGER = keys();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @TestConfiguration
    static class Keys {
        @Bean
        @Primary
        ChatEventVerifier testVerifier(ChatEventsProperties properties) {
            return new ChatEventVerifier(NimbusJwtDecoder.withPublicKey((RSAPublicKey) GOOGLE.getPublic()).build(), properties);
        }
    }

    @LocalServerPort
    int port;

    @Autowired
    NotificationPublisher publisher;

    @Autowired
    NotificationCenter center;

    @Autowired
    TransactionTemplate tx;

    private final RestClient client = RestClient.builder()
        .defaultStatusHandler(HttpStatusCode::isError, (req, res) -> { })
        .build();

    private record Reply(int status, String body) {
    }

    @AfterEach
    void clean() {
        jdbc.execute("DELETE FROM notifications");
        jdbc.execute("DELETE FROM notification_preferences");
    }

    private static KeyPair keys() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);

            return generator.generateKeyPair();
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String token(KeyPair pair, String issuer, String audience, long validForSeconds) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(issuer).audience(audience)
            .issueTime(Date.from(Instant.now().minusSeconds(10)))
            .expirationTime(Date.from(Instant.now().plusSeconds(validForSeconds))).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).type(JOSEObjectType.JWT).build(), claims);
        jwt.sign(new RSASSASigner((RSAPrivateKey) pair.getPrivate()));

        return jwt.serialize();
    }

    private Reply post(String authorization, String body) {
        var spec = client.post().uri("http://localhost:" + port + "/chat/events").contentType(MediaType.APPLICATION_JSON);

        if (authorization != null) {
            spec = spec.header("Authorization", authorization);
        }

        var response = spec.body(body).retrieve().toEntity(String.class);

        return new Reply(response.getStatusCode().value(), response.getBody());
    }

    private Reply asGoogle(String body) throws Exception {
        return post("Bearer " + token(GOOGLE, ISSUER, AUDIENCE, 300), body);
    }

    private static String message(TMember member, String text, int commandId) throws Exception {
        Map<String, Object> message = commandId > 0
            ? Map.of("text", "/x", "slashCommand", Map.of("commandId", commandId))
            : Map.of("text", text);

        return JSON.writeValueAsString(Map.of("type", "MESSAGE", "message", message,
            "user", Map.of("name", "users/42", "email", member.getDomainEmail()),
            "space", Map.of("name", "spaces/AAA", "type", "ROOM")));
    }

    @Test
    void everythingWithoutAProperGoogleTokenIsRefusedWith401() throws Exception {
        TMember member = newMember("Ewa", "Mazowiecka", "mazowieckie");
        String body = message(member, "", 1);

        assertThat(post(null, body).status()).isEqualTo(401);
        assertThat(post("Bearer ", body).status()).isEqualTo(401);
        assertThat(post("Bearer not-a-jwt", body).status()).isEqualTo(401);
        assertThat(post("Basic abc", body).status()).isEqualTo(401);
        // a bad signature: valid claims signed with another key
        assertThat(post("Bearer " + token(STRANGER, ISSUER, AUDIENCE, 300), body).status()).isEqualTo(401);
        // right key, but meant for another app, issued by someone else, or expired
        assertThat(post("Bearer " + token(GOOGLE, ISSUER, "999", 300), body).status()).isEqualTo(401);
        assertThat(post("Bearer " + token(GOOGLE, "someone@else.example", AUDIENCE, 300), body).status()).isEqualTo(401);
        assertThat(post("Bearer " + token(GOOGLE, ISSUER, AUDIENCE, -3600), body).status()).isEqualTo(401);
        assertThat(post("Bearer " + token(GOOGLE, ISSUER, AUDIENCE, 300), body).status()).isEqualTo(200);
    }

    @Test
    void panelCommandListsOnlyTheAskersUnreadTitlesPrivately() throws Exception {
        TMember asker = newMember("Ewa", "Mazowiecka", "mazowieckie");
        TMember other = newMember("Jan", "Slaski", "slaskie");
        tx.executeWithoutResult(s -> {
            publisher.publish(new NotificationRequest(NotificationKind.MANDATE_GRANTED, new Audience.OfMember(asker.getId()),
                3L, Map.of("organ", "Zarząd Krajowy")));
            publisher.publish(new NotificationRequest(NotificationKind.MANDATE_ENDED, new Audience.OfMember(other.getId()),
                4L, Map.of("organ", "Komisja")));
        });

        Reply reply = asGoogle(message(asker, "", 1));
        var json = JSON.readTree(reply.body());

        assertThat(reply.status()).isEqualTo(200);
        assertThat(json.path("text").asString()).contains("Nieprzeczytane powiadomienia: 1",
                "Nadano Ci mandat w organie Zarząd Krajowy", "https://panel.example.org/powiadomienia")
            .doesNotContain("Komisja", "Ewa", "Mazowiecka");
        assertThat(json.path("privateMessageViewer").path("name").asString()).isEqualTo("users/42");
        assertThat(reply.body()).contains("markRead", "muteCategory");
    }

    @Test
    void casesCommandShowsCountsOnlyToThoseWhoMayReadRecruitment() throws Exception {
        TMember zo = newMember("Zo", "Member", "mazowieckie");
        grant(zo, board("mazowieckie"), "COORDINATOR");
        TMember plain = newMember("Plain", "Member", "mazowieckie");

        assertThat(JSON.readTree(asGoogle(message(plain, "", 2)).body()).path("text").asString())
            .isEqualTo("Nie masz dostępu do spraw rekrutacyjnych.");
        assertThat(JSON.readTree(asGoogle(message(zo, "", 2)).body()).path("text").asString())
            .startsWith("Nie ma otwartych spraw rekrutacyjnych.");
        assertThat(JSON.readTree(asGoogle(message(zo, "sprawy", 0)).body()).path("text").asString())
            .startsWith("Nie ma otwartych spraw rekrutacyjnych.");
    }

    @Test
    void feesCommandAnswersAboutTheAskersOwnArrearsOnly() throws Exception {
        TMember member = newMember("Ala", "Skladka", "mazowieckie");

        assertThat(JSON.readTree(asGoogle(message(member, "", 3)).body()).path("text").asString())
            .startsWith("Nie masz zaległości w składkach.");
    }

    @Test
    void anUnknownUserOrDomainIsNotServedAndOtherTextGetsOnlyTheHelp() throws Exception {
        TMember member = newMember("Ala", "Known", "mazowieckie");
        String stranger = JSON.writeValueAsString(Map.of("type", "MESSAGE", "message", Map.of("text", "panel"),
            "user", Map.of("name", "users/7", "email", "ktos@gmail.com"), "space", Map.of("type", "DM")));

        assertThat(JSON.readTree(asGoogle(stranger).body()).path("text").asString()).startsWith("Nie rozpoznaję");
        assertThat(JSON.readTree(asGoogle(message(member, "zatwierdź sprawę 5", 0)).body()).path("text").asString())
            .isEqualTo(ChatCommands.HELP);
    }

    @Test
    void cardActionsTouchOnlyTheAskersOwnNotifications() throws Exception {
        TMember asker = newMember("Ewa", "Mazowiecka", "mazowieckie");
        TMember other = newMember("Jan", "Slaski", "slaskie");
        tx.executeWithoutResult(s -> {
            publisher.publish(new NotificationRequest(NotificationKind.FEE_ARREARS, new Audience.OfMember(asker.getId()),
                1L, Map.of()));
            publisher.publish(new NotificationRequest(NotificationKind.FEE_ARREARS, new Audience.OfMember(other.getId()),
                2L, Map.of()));
        });
        long ownId = center.list(asker.getId(), 0, 5, false).items().getFirst().id();
        long foreignId = center.list(other.getId(), 0, 5, false).items().getFirst().id();

        asGoogle(click(asker, "markRead", "id", Long.toString(foreignId)));
        assertThat(center.unreadCount(other.getId())).isEqualTo(1);

        assertThat(JSON.readTree(asGoogle(click(asker, "markRead", "id", Long.toString(ownId))).body()).path("text").asString())
            .isEqualTo("Oznaczono jako przeczytane.");
        assertThat(center.unreadCount(asker.getId())).isZero();

        asGoogle(click(asker, "muteCategory", "category", "FEES"));
        assertThat(center.preferences(asker.getId())).filteredOn(p -> p.category().name().equals("FEES"))
            .singleElement().satisfies(p -> assertThat(p.modes().get(
                org.mlodzirazem.panel.services.panelapi.notifications.NotificationChannel.CHAT).name()).isEqualTo("OFF"));
    }

    @Test
    void noCommandOrActionChangesRecruitmentOrDecisions() throws Exception {
        TMember zo = newMember("Zo", "Member", "mazowieckie");
        grant(zo, board("mazowieckie"), "COORDINATOR");
        long before = rows();

        for (int command : new int[]{1, 2, 3}) {
            asGoogle(message(zo, "", command));
        }
        asGoogle(click(zo, "approveCase", "id", "1"));
        asGoogle(message(zo, "przyjmij kandydata nr 1", 0));

        assertThat(rows()).isEqualTo(before);
    }

    private long rows() {
        return jdbc.queryForObject("SELECT (SELECT count(*) FROM recruitment_cases) + (SELECT count(*) FROM recruitment_decisions)"
            + " + (SELECT count(*) FROM recruitment_case_events) + (SELECT count(*) FROM body_memberships)", Long.class);
    }

    private static String click(TMember member, String function, String key, String value) throws Exception {
        return JSON.writeValueAsString(Map.of("type", "CARD_CLICKED",
            "action", Map.of("actionMethodName", function, "parameters", java.util.List.of(Map.of("key", key, "value", value))),
            "user", Map.of("name", "users/42", "email", member.getDomainEmail()),
            "space", Map.of("name", "spaces/AAA", "type", "DM")));
    }
}
