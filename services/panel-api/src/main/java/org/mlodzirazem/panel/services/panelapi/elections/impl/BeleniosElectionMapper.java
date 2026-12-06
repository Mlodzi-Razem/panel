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

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.elections.AcceptanceVotes;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

final class BeleniosElectionMapper {
    static final String AUTHENTICATION = "google";
    static final String LANGUAGE = "pl";
    static final String GROUP = "Ed25519";
    static final int VERSION = 1;
    static final int BOOTH = 2;

    static final List<String> ACCEPTANCE_ANSWERS = List.of("Za", "Przeciw", "Wstrzymuję się");

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private BeleniosElectionMapper() {
    }

    record Parsed(List<Integer> votes, @Nullable Integer blank) {
    }

    static ObjectNode newDraft(String title, List<String> answers, boolean blank, int seats, String authority) {
        return draft(template(title, answers, blank, seats, authority));
    }

    static ObjectNode newAcceptanceDraft(String title, List<String> candidates, String authority) {
        return draft(acceptanceTemplate(title, candidates, authority));
    }

    static ObjectNode withContent(JsonNode current, String title, List<String> answers, boolean blank, int seats,
                                  String authority) {
        return withTemplate(current, template(title, answers, blank, seats, authority));
    }

    static ObjectNode withAcceptanceContent(JsonNode current, String title, List<String> candidates, String authority) {
        return withTemplate(current, acceptanceTemplate(title, candidates, authority));
    }

    private static ObjectNode draft(ObjectNode template) {
        ObjectNode draft = JSON.createObjectNode();
        draft.put("version", VERSION);
        draft.putArray("owners");
        draft.set("questions", template);
        draft.putArray("languages").add(LANGUAGE);
        draft.put("booth", BOOTH);
        draft.set("authentication", authentication());
        draft.put("group", GROUP);

        return draft;
    }

    private static ObjectNode withTemplate(JsonNode current, ObjectNode template) {
        ObjectNode draft = current instanceof ObjectNode object ? object.deepCopy() : JSON.createObjectNode();
        draft.set("questions", template);
        draft.putArray("languages").add(LANGUAGE);
        draft.set("authentication", authentication());
        draft.put("group", GROUP);

        return draft;
    }

    static ObjectNode template(String title, List<String> answers, boolean blank, int seats, String authority) {
        ObjectNode template = shell(title, authority);

        ObjectNode question = template.putArray("questions").addObject();
        ArrayNode list = question.putArray("answers");
        answers.forEach(list::add);

        question.put("blank", blank);
        question.put("min", 0);
        question.put("max", Math.max(1, Math.min(seats, answers.size())));
        question.put("question", title);

        return template;
    }

    static ObjectNode acceptanceTemplate(String title, List<String> candidates, String authority) {
        ObjectNode template = shell(title, authority);
        ArrayNode questions = template.putArray("questions");

        for (String candidate : candidates) {
            ObjectNode question = questions.addObject();
            ArrayNode list = question.putArray("answers");
            ACCEPTANCE_ANSWERS.forEach(list::add);

            question.put("blank", false);
            question.put("min", 1);
            question.put("max", 1);
            question.put("question", candidate);
        }

        return template;
    }

    private static ObjectNode shell(String title, String authority) {
        ObjectNode template = JSON.createObjectNode();
        template.put("description", title);
        template.put("name", title);
        template.put("administrator", "Panel");
        template.put("credential_authority", authority);

        return template;
    }

    static ArrayNode authentication() {
        ArrayNode authentication = JSON.createArrayNode();
        authentication.add("Configured");
        authentication.add(AUTHENTICATION);

        return authentication;
    }

    static Parsed parseResult(@Nullable JsonNode result, int candidates, boolean blank) {
        JsonNode first = result == null ? null : result.path("result").path(0);

        if (first == null || !first.isArray() || first.size() != candidates + (blank ? 1 : 0)) {
            throw new RuleViolationException("BELENIOS_RESULT_MALFORMED", "The result of the election has an unexpected shape");
        }

        List<Integer> votes = new ArrayList<>();

        for (int i = blank ? 1 : 0; i < first.size(); i++) {
            JsonNode value = first.get(i);

            if (!value.isNumber() || value.asInt() < 0) {
                throw new RuleViolationException("BELENIOS_RESULT_MALFORMED", "The result contains an invalid count");
            }

            votes.add(value.asInt());
        }

        return new Parsed(List.copyOf(votes), blank ? first.get(0).asInt() : null);
    }

    static List<AcceptanceVotes> parseAcceptanceResult(@Nullable JsonNode result, int candidates) {
        JsonNode all = result == null ? null : result.path("result");

        if (all == null || !all.isArray() || all.size() != candidates) {
            throw new RuleViolationException("BELENIOS_RESULT_MALFORMED", "The result of the election has an unexpected shape");
        }

        List<AcceptanceVotes> votes = new ArrayList<>();

        for (JsonNode question : all) {
            if (!question.isArray() || question.size() != ACCEPTANCE_ANSWERS.size()) {
                throw new RuleViolationException("BELENIOS_RESULT_MALFORMED",
                    "The result of the election has an unexpected shape");
            }

            int[] counts = new int[ACCEPTANCE_ANSWERS.size()];

            for (int i = 0; i < counts.length; i++) {
                JsonNode value = question.get(i);

                if (!value.isNumber() || value.asInt() < 0) {
                    throw new RuleViolationException("BELENIOS_RESULT_MALFORMED", "The result contains an invalid count");
                }

                counts[i] = value.asInt();
            }

            votes.add(new AcceptanceVotes(counts[0], counts[1], counts[2]));
        }

        return List.copyOf(votes);
    }
}
