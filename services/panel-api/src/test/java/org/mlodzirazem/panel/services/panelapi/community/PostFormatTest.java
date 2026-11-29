/*
 * Copyright (C) 2025 Stowarzyszenie Młodzi Razem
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

package org.mlodzirazem.panel.services.panelapi.community;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PostFormatTest {
    @Test
    void encodesAndDecodesAQuestionWithATopic() {
        String text = PostFormat.encode(PostKind.QUESTION, "#Kampanie", "Jak zacząć?\nDruga linia.", List.of(), "Ada K.");

        assertThat(text).startsWith("[Pytanie] #kampanie\n\nJak zacząć?").endsWith("\n\n— Ada K.");

        PostFormat.Decoded decoded = PostFormat.decode(text);

        assertThat(decoded.kind()).isEqualTo(PostKind.QUESTION);
        assertThat(decoded.topic()).isEqualTo("kampanie");
        assertThat(decoded.body()).isEqualTo("Jak zacząć?\nDruga linia.");
        assertThat(decoded.authorLabel()).isEqualTo("Ada K.");
        assertThat(decoded.options()).isEmpty();
    }

    @Test
    void pollOptionsRoundTrip() {
        String text = PostFormat.encode(PostKind.POLL, null, "Kiedy zjazd?", List.of("Sobota", "Niedziela"), "Jan N.");
        PostFormat.Decoded decoded = PostFormat.decode(text);

        assertThat(decoded.kind()).isEqualTo(PostKind.POLL);
        assertThat(decoded.topic()).isNull();
        assertThat(decoded.options()).containsExactly("Sobota", "Niedziela");
        assertThat(decoded.body()).isEqualTo("Kiedy zjazd?");
    }

    @Test
    void aMessageTypedInChatIsAPlainDiscussion() {
        PostFormat.Decoded decoded = PostFormat.decode("Cześć wszystkim, ktoś ma szablon plakatu?");

        assertThat(decoded.kind()).isEqualTo(PostKind.DISCUSSION);
        assertThat(decoded.topic()).isNull();
        assertThat(decoded.authorLabel()).isNull();
        assertThat(decoded.body()).isEqualTo("Cześć wszystkim, ktoś ma szablon plakatu?");
    }

    @Test
    void optionLinesAreOnlyOptionsInAPoll() {
        PostFormat.Decoded decoded = PostFormat.decode("[Dyskusja]\n\n○ to nie jest opcja");

        assertThat(decoded.options()).isEmpty();
        assertThat(decoded.body()).isEqualTo("○ to nie jest opcja");
    }

    @Test
    void topicsAreNormalised() {
        assertThat(PostFormat.normalizeTopic("  ##Zbiórka Podpisów! ")).isEqualTo("zbiórkapodpisów");
        assertThat(PostFormat.normalizeTopic("###")).isNull();
        assertThat(PostFormat.normalizeTopic(null)).isNull();
        assertThat(PostFormat.normalizeTopic("a".repeat(80))).hasSize(PostFormat.MAX_TOPIC);
    }
}
