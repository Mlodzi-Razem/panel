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
package org.mlodzirazem.panel.services.panelapi.elections.impl.belenios;

import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class BeleniosSetupGuard {
    private static final String SERVER_TRUSTEE = "server";

    private BeleniosSetupGuard() {
    }

    public enum Code {
        INVALID_STRUCTURE,
        NO_THRESHOLD_MODE,
        BASIC_TRUSTEE_PRESENT,
        MULTIPLE_THRESHOLD_SETS,
        THRESHOLD_MISMATCH,
        KEY_COUNT_MISMATCH,
        SERVER_TRUSTEE
    }

    public record Violation(Code code, String message) {
    }

    public static List<Violation> check(JsonNode trustees, int expectedTrustees, int expectedThreshold) {
        List<Violation> violations = new ArrayList<>();

        if (trustees == null || !trustees.isArray() || trustees.isEmpty()) {
            violations.add(new Violation(Code.INVALID_STRUCTURE, "Trustees list is missing or empty"));

            return violations;
        }

        int pedersenSets = 0;
        int serverKeys = 0;
        boolean serverReported = false;

        for (JsonNode kind : trustees) {
            String type = kindName(kind);
            JsonNode body = kindBody(kind);

            if ("Single".equals(type)) {
                if (isServer(body.path("name"))) {
                    serverKeys++;
                } else {
                    violations.add(new Violation(Code.BASIC_TRUSTEE_PRESENT,
                        "A single-key (basic mode) trustee is present"));
                }
            } else if ("Pedersen".equals(type)) {
                pedersenSets++;
                serverReported = checkThresholdSet(body, expectedTrustees, expectedThreshold, violations, serverReported);
            } else {
                violations.add(new Violation(Code.INVALID_STRUCTURE, "Unknown trustee kind"));
            }
        }

        if (pedersenSets == 0) {
            violations.add(new Violation(Code.NO_THRESHOLD_MODE, "Threshold mode is not used"));
        }

        if (serverKeys > 1 || (serverKeys == 1 && pedersenSets == 0)) {
            report(violations, serverReported);
        }

        if (pedersenSets > 1) {
            violations.add(new Violation(Code.MULTIPLE_THRESHOLD_SETS, "More than one threshold set is present"));
        }

        return violations;
    }

    private static boolean checkThresholdSet(JsonNode body, int expectedTrustees, int expectedThreshold,
                                             List<Violation> violations, boolean serverReported) {
        JsonNode threshold = body.path("threshold");

        if (!threshold.isNumber() || threshold.asInt() != expectedThreshold) {
            violations.add(new Violation(Code.THRESHOLD_MISMATCH, "Threshold differs from the expected value"));
        }

        JsonNode keys = body.path("verification_keys");
        JsonNode certs = body.path("certs");
        int keyCount = keys.isArray() ? keys.size() : -1;
        int certCount = certs.isArray() ? certs.size() : -1;

        if (keyCount != expectedTrustees || (certCount != -1 && certCount != keyCount)) {
            violations.add(new Violation(Code.KEY_COUNT_MISMATCH, "Number of trustee keys differs from the expected value"));
        }

        boolean reported = serverReported;

        if (keys.isArray()) {
            for (JsonNode key : keys) {
                if (isServer(key.path("name"))) {
                    reported = report(violations, reported);
                }
            }
        }

        return reported;
    }

    private static boolean report(List<Violation> violations, boolean alreadyReported) {
        if (!alreadyReported) {
            violations.add(new Violation(Code.SERVER_TRUSTEE, "The server is configured as a trustee"));
        }

        return true;
    }

    private static boolean isServer(JsonNode name) {
        return name.isString() && SERVER_TRUSTEE.equals(name.asString("").strip().toLowerCase(Locale.ROOT));
    }

    private static String kindName(JsonNode kind) {
        if (kind.isArray() && kind.size() == 2 && kind.get(0).isString()) {
            return kind.get(0).asString("");
        }

        return "";
    }

    private static JsonNode kindBody(JsonNode kind) {
        if (kind.isArray() && kind.size() == 2) {
            return kind.get(1);
        }

        return kind.path("");
    }
}
