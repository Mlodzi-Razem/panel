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
package org.mlodzirazem.panel.services.panelapi.elections;

import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class TrusteeRules {
    public static final int TRUSTEE_COUNT = 3;
    public static final int THRESHOLD = 2;

    private TrusteeRules() {
    }

    public record Candidate(long memberId, boolean commissionChair, boolean itProxy, boolean candidateInElection) {
    }

    public static long credentialAuthority(List<Candidate> candidates) {
        if (candidates.size() != TRUSTEE_COUNT) {
            throw new RuleViolationException("TRUSTEES_COUNT_INVALID",
                "Exactly " + TRUSTEE_COUNT + " commission members are the trustees of an election");
        }

        Set<Long> distinct = new HashSet<>();

        for (Candidate candidate : candidates) {
            if (!distinct.add(candidate.memberId())) {
                throw new RuleViolationException("TRUSTEES_DUPLICATE", "A member can be a trustee only once");
            }

            if (candidate.itProxy()) {
                throw new RuleViolationException("TRUSTEE_IS_IT_PROXY",
                    "The IT proxy runs the infrastructure and cannot be a trustee");
            }

            if (candidate.candidateInElection()) {
                throw new RuleViolationException("TRUSTEE_IS_CANDIDATE",
                    "A candidate of the election cannot be its trustee");
            }
        }

        List<Candidate> chairs = candidates.stream().filter(Candidate::commissionChair).toList();

        if (chairs.size() != 1) {
            throw new RuleViolationException("TRUSTEES_CHAIR_REQUIRED",
                "Exactly one trustee must be the chair of the commission: the chair is the credential authority");
        }

        return chairs.getFirst().memberId();
    }
}
