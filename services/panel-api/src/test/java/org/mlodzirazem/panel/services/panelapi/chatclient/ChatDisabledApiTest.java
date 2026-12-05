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

package org.mlodzirazem.panel.services.panelapi.chatclient;

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.api.v1.ApiTestSupport;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;

import static org.assertj.core.api.Assertions.assertThat;

class ChatDisabledApiTest extends ApiTestSupport {
    @Test
    void theChatClientIsNotExposedWhenTheFlagIsOff() {
        TMember member = linked(newMember("Ola", "Czat", "mazowieckie"));

        assertThat(get(member, "/chat/spaces").status()).isEqualTo(404);
        assertThat(get(member, "/chat/spaces/spaces~AAA/messages").status()).isEqualTo(404);
    }
}
