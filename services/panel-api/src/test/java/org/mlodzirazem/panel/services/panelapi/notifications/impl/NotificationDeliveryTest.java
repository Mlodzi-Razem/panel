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

package org.mlodzirazem.panel.services.panelapi.notifications.impl;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.community.ChatCard;
import org.mlodzirazem.panel.services.panelapi.community.ChatSpaceClient;
import org.mlodzirazem.panel.services.panelapi.community.CommunityBackendException;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailDispatch;
import org.mlodzirazem.panel.services.panelapi.mail.api.MailMessage;
import org.mlodzirazem.panel.services.panelapi.mail.api.TransactionalMail;
import org.mlodzirazem.panel.services.panelapi.notifications.Audience;
import org.mlodzirazem.panel.services.panelapi.notifications.DeliveryMode;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationCategory;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationCenter;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationChannel;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationKind;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationPublisher;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationRequest;
import org.mlodzirazem.panel.services.panelapi.notifications.OrganPost;
import org.mlodzirazem.panel.services.panelapi.notifications.PreferenceChange;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The outward channels with the Chat client and the mail module replaced by mocks (no call reaches Google): the first
 * attempt runs from the Modulith event after commit, a failure keeps the row for a retry with the error as a code, the
 * digest sends one mail, and nothing sent carries a name or an address of a person.
 */
@SpringBootTest(properties = {
    "panel.notifications.chat.enabled=true",
    "panel.notifications.chat.min-interval=0s",
    "panel.notifications.mail.enabled=true",
    "panel.notifications.mail.digest-at=00:00",
    "panel.notifications.panel-base-url=https://panel.example.org"
})
@PostgresTest
class NotificationDeliveryTest extends DomainTestSupport {
    @Autowired
    NotificationPublisher publisher;

    @Autowired
    NotificationCenter center;

    @Autowired
    DeliveryDispatcher dispatcher;

    @Autowired
    TransactionTemplate tx;

    @MockitoBean
    ChatSpaceClient chat;

    @MockitoBean
    TransactionalMail mail;

    @BeforeEach
    void mocks() {
        reset(chat, mail);
        when(chat.directSpace(anyString())).thenReturn("spaces/DM1");
        when(mail.sendAfterCommit(any())).thenReturn(MailDispatch.SCHEDULED);
    }

    @AfterEach
    void clean() {
        jdbc.execute("DELETE FROM notification_organ_posts");
        jdbc.execute("DELETE FROM notifications");
        jdbc.execute("DELETE FROM notification_preferences");
        jdbc.execute("DELETE FROM notification_chat_spaces");
        jdbc.execute("DELETE FROM chat_channel_bindings WHERE owner_ref ~ '^[0-9]+$' AND owner_kind = 'BODY'");
    }

    private void publish(NotificationRequest request) {
        tx.executeWithoutResult(status -> publisher.publish(request));
    }

    private NotificationRequest mandate(TMember member) {
        return new NotificationRequest(NotificationKind.MANDATE_GRANTED, new Audience.OfMember(member.getId()), 1L,
            Map.of("organ", "Zarząd Okręgu Mazowieckiego"));
    }

    private List<String> deliveryStates() {
        return jdbc.queryForList("SELECT channel || ':' || status || ':' || coalesce(error_code, '-') FROM notification_deliveries"
            + " ORDER BY channel", String.class);
    }

    private void awaitNoPending() throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            Integer pending = jdbc.queryForObject("SELECT count(*) FROM notification_deliveries WHERE status = 'PENDING'",
                Integer.class);

            if (pending != null && pending == 0) {
                return;
            }

            Thread.sleep(100);
        }
    }

    @Test
    void theFirstAttemptRunsFromTheEventAndSendsOnlyATitleAndALink() throws Exception {
        TMember member = newMember("Ewa", "Mazowiecka", "mazowieckie");

        publish(mandate(member));
        awaitNoPending();

        assertThat(deliveryStates()).containsExactly("CHAT:SENT:-", "EMAIL:SENT:-");

        ArgumentCaptor<ChatCard> card = ArgumentCaptor.forClass(ChatCard.class);
        verify(chat).sendCard(eq("spaces/DM1"), card.capture());
        assertThat(card.getValue().title()).isEqualTo("Nadano Ci mandat w organie Zarząd Okręgu Mazowieckiego");
        assertThat(card.getValue().url()).isEqualTo("https://panel.example.org/bodies/1");
        assertThat(card.getValue().title() + card.getValue().url()).doesNotContain("Ewa", "Mazowiecka", "@");

        ArgumentCaptor<MailMessage> message = ArgumentCaptor.forClass(MailMessage.class);
        verify(mail).sendAfterCommit(message.capture());
        assertThat(message.getValue().recipient()).isEqualTo(member.getDomainEmail());
        assertThat(message.getValue().textBody()).contains("https://panel.example.org/bodies/1",
            "https://panel.example.org/powiadomienia/ustawienia").doesNotContain("Ewa");
        assertThat(message.getValue().htmlBody()).contains("<a href=\"https://panel.example.org/bodies/1\"")
            .doesNotContain("Ewa");
    }

    @Test
    void aChatFailureIsKeptAsACodeAndRetriedWithABackoffUntilTheAttemptsRunOut() throws Exception {
        TMember member = newMember("Jan", "Slaski", "slaskie");
        org.mockito.Mockito.doThrow(new CommunityBackendException("CHAT_HTTP_500")).when(chat).sendCard(anyString(), any());
        center.savePreferences(member.getId(), List.of(new PreferenceChange(NotificationCategory.MANDATES_PERSONAL,
            NotificationChannel.EMAIL, DeliveryMode.OFF)));

        publish(mandate(member));
        Thread.sleep(1500);

        assertThat(deliveryStates()).containsExactly("CHAT:PENDING:CHAT_HTTP_500");
        Integer attempts = jdbc.queryForObject("SELECT attempts FROM notification_deliveries", Integer.class);
        Boolean later = jdbc.queryForObject("SELECT next_attempt_at > now() FROM notification_deliveries", Boolean.class);
        assertThat(attempts).isEqualTo(1);
        assertThat(later).isTrue();

        // the retry sweep does nothing before the time...
        assertThat(dispatcher.dispatchDue()).isZero();

        // ...and each retry after it fails again, until the allowed attempts (6) are used: FAILED, with the code
        for (int i = 0; i < 5; i++) {
            jdbc.update("UPDATE notification_deliveries SET next_attempt_at = now() - interval '1 second'");
            assertThat(dispatcher.dispatchDue()).isEqualTo(1);
        }

        assertThat(deliveryStates()).containsExactly("CHAT:FAILED:CHAT_HTTP_500");
        assertThat(jdbc.queryForObject("SELECT attempts FROM notification_deliveries", Integer.class)).isEqualTo(6);
    }

    @Test
    void theDigestIsOneMailAndAnOptionalCategoryHonoursTheChoice() throws Exception {
        TMember member = newMember("Ala", "Digest", "mazowieckie");
        center.savePreferences(member.getId(), List.of(
            new PreferenceChange(NotificationCategory.FEES, NotificationChannel.EMAIL, DeliveryMode.DIGEST)));

        publish(new NotificationRequest(NotificationKind.FEE_ARREARS, new Audience.OfMember(member.getId()),
            member.getId(), Map.of(), "2026-12"));
        publish(new NotificationRequest(NotificationKind.FEE_PAYMENT_BOOKED, new Audience.OfMember(member.getId()), 9L,
            Map.of(), "ONCE"));
        Thread.sleep(500);

        // nothing goes out at once for a digest
        verify(mail, never()).sendAfterCommit(any());
        verify(chat, never()).sendCard(anyString(), any());
        assertThat(deliveryStates()).containsExactly("EMAIL:PENDING:-", "EMAIL:PENDING:-");

        // rows made after today's digest time wait for tomorrow; backdate them to before it
        assertThat(dispatcher.sendDigests()).isZero();
        jdbc.update("UPDATE notification_deliveries SET created_at = now() - interval '1 day'");

        assertThat(dispatcher.sendDigests()).isEqualTo(1);
        ArgumentCaptor<MailMessage> message = ArgumentCaptor.forClass(MailMessage.class);
        verify(mail).sendAfterCommit(message.capture());
        assertThat(message.getValue().subject()).contains("(2)");
        assertThat(message.getValue().textBody()).contains("Masz zaległość w opłacaniu składek",
            "Zaksięgowano Twoją wpłatę składki").doesNotContain("Ala", "Digest");
        assertThat(deliveryStates()).containsExactly("EMAIL:SENT:-", "EMAIL:SENT:-");
        assertThat(dispatcher.sendDigests()).isZero();
    }

    @Test
    void anOrganEventGoesToTheSpaceBoundToTheOrganAndNowhereWithoutBinding() throws Exception {
        long boardId = board("mazowieckie").getId();
        OrganPost post = OrganPost.ofBody(NotificationKind.ORGAN_COMPOSITION_CHANGED, boardId, boardId,
            Map.of("organ", "Zarząd Okręgu Mazowieckiego"));

        tx.executeWithoutResult(status -> publisher.postToOrganSpace(post));
        awaitOrganPost();

        assertThat(jdbc.queryForObject("SELECT status || ':' || coalesce(error_code, '-') FROM notification_organ_posts",
            String.class)).isEqualTo("SKIPPED:NO_BINDING");
        verify(chat, never()).createThread(anyString(), anyString());

        jdbc.update("DELETE FROM notification_organ_posts");
        jdbc.update("INSERT INTO chat_channel_bindings (owner_kind, owner_ref, purpose, provider, space_name)"
            + " VALUES ('BODY', ?, 'ANNOUNCEMENTS', 'GOOGLE_CHAT', 'spaces/AAA')", Long.toString(boardId));

        tx.executeWithoutResult(status -> publisher.postToOrganSpace(post));
        awaitOrganPost();

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(chat, timeout(5000).atLeastOnce()).createThread(eq("spaces/AAA"), text.capture());
        assertThat(text.getValue()).isEqualTo("Zmienił się skład organu Zarząd Okręgu Mazowieckiego\n"
            + "https://panel.example.org/bodies/" + boardId);
        assertThat(jdbc.queryForObject("SELECT status FROM notification_organ_posts", String.class)).isEqualTo("SENT");

        // the same event on the same day is queued once
        Integer queued = tx.execute(status -> publisher.postToOrganSpace(post));
        assertThat(queued).isZero();
    }

    private void awaitOrganPost() throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            Integer pending = jdbc.queryForObject(
                "SELECT count(*) FROM notification_organ_posts WHERE status = 'PENDING'", Integer.class);
            Integer all = jdbc.queryForObject("SELECT count(*) FROM notification_organ_posts", Integer.class);

            if (pending != null && pending == 0 && all != null && all > 0) {
                return;
            }

            Thread.sleep(100);
        }
    }
}
