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
package org.mlodzirazem.panel.services.panelapi.elections.impl;

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.elections.AcceptanceVotes;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BeleniosElectionMapperTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void theDraftAsksForOneToKOfNWithGoogleAuthenticationAndACredentialAuthority() {
        JsonNode draft = BeleniosElectionMapper.newDraft("Wybory", List.of("A", "B", "C"), true, 2, "Cezary");

        assertThat(draft.path("authentication").get(0).asString()).isEqualTo("Configured");
        assertThat(draft.path("authentication").get(1).asString()).isEqualTo("google");
        assertThat(draft.path("questions").path("credential_authority").asString()).isEqualTo("Cezary");
        assertThat(draft.path("questions").path("credential_authority").asString()).isNotEqualTo("server");

        JsonNode question = draft.path("questions").path("questions").get(0);

        assertThat(question.path("answers")).hasSize(3);
        assertThat(question.path("blank").asBoolean()).isTrue();
        assertThat(question.path("min").asInt()).isZero();
        assertThat(question.path("max").asInt()).isEqualTo(2);
    }

    @Test
    void theMaximumNeverExceedsTheNumberOfAnswers() {
        JsonNode draft = BeleniosElectionMapper.newDraft("Wybory", List.of("A"), false, 5, "Cezary");

        assertThat(draft.path("questions").path("questions").get(0).path("max").asInt()).isEqualTo(1);
    }

    @Test
    void anExistingDraftKeepsItsServerFieldsWhenTheContentIsReplaced() throws Exception {
        JsonNode current = JSON.readTree("{\"version\":1,\"owners\":[7],\"booth\":2,\"group\":\"X\",\"questions\":{}}");

        JsonNode merged = BeleniosElectionMapper.withContent(current, "Wybory", List.of("A", "B"), false, 1, "Cezary");

        assertThat(merged.path("owners").get(0).asInt()).isEqualTo(7);
        assertThat(merged.path("booth").asInt()).isEqualTo(2);
        assertThat(merged.path("group").asString()).isEqualTo("Ed25519");
        assertThat(merged.path("questions").path("questions")).hasSize(1);
    }

    @Test
    void theResultIsReadPerAnswerAndTheBlankCountComesFirst() throws Exception {
        BeleniosElectionMapper.Parsed plain = BeleniosElectionMapper.parseResult(JSON.readTree("{\"result\":[[5,3]]}"), 2,
            false);

        assertThat(plain.votes()).containsExactly(5, 3);
        assertThat(plain.blank()).isNull();

        BeleniosElectionMapper.Parsed withBlank = BeleniosElectionMapper.parseResult(
            JSON.readTree("{\"result\":[[4,5,3]]}"), 2, true);

        assertThat(withBlank.votes()).containsExactly(5, 3);
        assertThat(withBlank.blank()).isEqualTo(4);
    }

    @Test
    void aResultOfTheWrongShapeIsRefused() throws Exception {
        assertThatThrownBy(() -> BeleniosElectionMapper.parseResult(JSON.readTree("{\"result\":[[5]]}"), 2, false))
            .hasFieldOrPropertyWithValue("code", "BELENIOS_RESULT_MALFORMED");
        assertThatThrownBy(() -> BeleniosElectionMapper.parseResult(JSON.readTree("{\"result\":[[5,-1]]}"), 2, false))
            .hasFieldOrPropertyWithValue("code", "BELENIOS_RESULT_MALFORMED");
        assertThatThrownBy(() -> BeleniosElectionMapper.parseResult(null, 2, false))
            .hasFieldOrPropertyWithValue("code", "BELENIOS_RESULT_MALFORMED");
        assertThatThrownBy(() -> BeleniosElectionMapper.parseResult(JSON.readTree("{}"), 2, false))
            .hasFieldOrPropertyWithValue("code", "BELENIOS_RESULT_MALFORMED");
    }

    @Test
    void anAcceptanceBallotHasOneQuestionPerCandidateWithExactlyOneOfThreeAnswers() {
        JsonNode draft = BeleniosElectionMapper.newAcceptanceDraft("Wybory", List.of("Alfa Pierwszy", "Beta Drugi"),
            "Cezary");
        JsonNode questions = draft.path("questions").path("questions");

        assertThat(questions).hasSize(2);
        assertThat(questions.get(0).path("question").asString()).isEqualTo("Alfa Pierwszy");
        assertThat(questions.get(1).path("question").asString()).isEqualTo("Beta Drugi");

        for (JsonNode question : questions) {
            assertThat(question.path("answers")).hasSize(3);
            assertThat(question.path("answers").get(0).asString()).isEqualTo("Za");
            assertThat(question.path("answers").get(1).asString()).isEqualTo("Przeciw");
            assertThat(question.path("answers").get(2).asString()).isEqualTo("Wstrzymuję się");
            assertThat(question.path("blank").asBoolean()).isFalse();
            assertThat(question.path("min").asInt()).isEqualTo(1);
            assertThat(question.path("max").asInt()).isEqualTo(1);
        }

        assertThat(draft.path("questions").path("credential_authority").asString()).isEqualTo("Cezary");
        assertThat(draft.path("authentication").get(1).asString()).isEqualTo("google");
    }

    @Test
    void anExistingDraftKeepsItsServerFieldsWhenTheAcceptanceContentIsReplaced() throws Exception {
        JsonNode current = JSON.readTree("{\"version\":1,\"owners\":[7],\"booth\":2,\"questions\":{}}");

        JsonNode merged = BeleniosElectionMapper.withAcceptanceContent(current, "Wybory", List.of("A", "B", "C"),
            "Cezary");

        assertThat(merged.path("owners").get(0).asInt()).isEqualTo(7);
        assertThat(merged.path("questions").path("questions")).hasSize(3);
    }

    @Test
    void anAcceptanceResultIsReadAsAnArrayPerCandidate() throws Exception {
        List<AcceptanceVotes> parsed = BeleniosElectionMapper.parseAcceptanceResult(
            JSON.readTree("{\"result\":[[10,2,1],[3,3,0]]}"), 2);

        assertThat(parsed).containsExactly(new AcceptanceVotes(10, 2, 1), new AcceptanceVotes(3, 3, 0));
        assertThat(parsed.get(0).accepted()).isTrue();
        assertThat(parsed.get(0).margin()).isEqualTo(8);
        assertThat(parsed.get(1).accepted()).isFalse();
        assertThat(parsed.get(1).margin()).isZero();
    }

    @Test
    void anAcceptanceResultOfTheWrongShapeIsRefused() throws Exception {
        assertThatThrownBy(() -> BeleniosElectionMapper.parseAcceptanceResult(JSON.readTree("{\"result\":[[1,2,3]]}"), 2))
            .hasFieldOrPropertyWithValue("code", "BELENIOS_RESULT_MALFORMED");
        assertThatThrownBy(() -> BeleniosElectionMapper.parseAcceptanceResult(JSON.readTree("{\"result\":[[1,2]]}"), 1))
            .hasFieldOrPropertyWithValue("code", "BELENIOS_RESULT_MALFORMED");
        assertThatThrownBy(() -> BeleniosElectionMapper.parseAcceptanceResult(JSON.readTree("{\"result\":[[1,-2,3]]}"), 1))
            .hasFieldOrPropertyWithValue("code", "BELENIOS_RESULT_MALFORMED");
        assertThatThrownBy(() -> BeleniosElectionMapper.parseAcceptanceResult(null, 1))
            .hasFieldOrPropertyWithValue("code", "BELENIOS_RESULT_MALFORMED");
    }
}
