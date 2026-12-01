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

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class PushNotificationTest {
    private static String envelope(String payload) {
        String data = Base64.getEncoder().encodeToString(payload.getBytes(StandardCharsets.UTF_8));

        return "{\"message\":{\"data\":\"" + data + "\",\"messageId\":\"1\"},\"subscription\":\"projects/p/subscriptions/s\"}";
    }

    @Test
    void decodesEmailAndHistoryIdFromNumber() {
        PushNotification notification = PushNotification.decode(
            envelope("{\"emailAddress\":\"jan.kowalski@mlodzirazem.org\",\"historyId\":98765}")).orElseThrow();

        assertThat(notification.emailAddress()).isEqualTo("jan.kowalski@mlodzirazem.org");
        assertThat(notification.historyId()).isEqualTo(98765L);
    }

    @Test
    void decodesHistoryIdFromString() {
        PushNotification notification = PushNotification.decode(
            envelope("{\"emailAddress\":\"a@mlodzirazem.org\",\"historyId\":\"42\"}")).orElseThrow();

        assertThat(notification.historyId()).isEqualTo(42L);
    }

    @Test
    void rejectsEnvelopeWithoutData() {
        assertThat(PushNotification.decode("{\"message\":{}}")).isEmpty();
    }

    @Test
    void rejectsNotBase64Data() {
        assertThat(PushNotification.decode("{\"message\":{\"data\":\"!!!\"}}")).isEmpty();
    }

    @Test
    void rejectsPayloadWithoutFields() {
        assertThat(PushNotification.decode(envelope("{\"historyId\":1}"))).isEmpty();
        assertThat(PushNotification.decode(envelope("{\"emailAddress\":\"a@mlodzirazem.org\"}"))).isEmpty();
        assertThat(PushNotification.decode(envelope("{\"emailAddress\":\"\",\"historyId\":1}"))).isEmpty();
    }

    @Test
    void rejectsBrokenJson() {
        assertThat(PushNotification.decode("not json")).isEmpty();
    }

    @Test
    void toStringDoesNotExposeAddress() {
        PushNotification notification = new PushNotification("jan.kowalski@mlodzirazem.org", 7L);

        assertThat(notification.toString()).doesNotContain("jan.kowalski").contains("7");
    }
}
