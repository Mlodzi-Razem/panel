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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class TrusteeRules {
    public static final int TRUSTEE_COUNT = 3;
    public static final int THRESHOLD = 2;
    public static final int MIN_TRUSTEES = 3;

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

    public static int threshold(int trustees) {
        if (trustees < MIN_TRUSTEES) {
            throw new RuleViolationException("NOT_ENOUGH_TRUSTEES",
                "At least " + MIN_TRUSTEES + " commission members are needed to run the election");
        }

        return trustees / 2 + 1;
    }

    public record Member(long memberId, boolean chair, boolean viceChair, boolean candidate, boolean itProxy) {
    }

    public record Appointment(List<Long> trustees, long credentialAuthority, int threshold, List<Long> excluded) {
    }

    public static Appointment appoint(List<Member> commission) {
        List<Member> serving = new ArrayList<>();
        List<Long> excluded = new ArrayList<>();
        Set<Long> seen = new HashSet<>();

        for (Member member : commission) {
            if (!seen.add(member.memberId())) {
                continue;
            }

            if (member.candidate()) {
                excluded.add(member.memberId());
            } else if (!member.itProxy()) {
                serving.add(member);
            }
        }

        threshold(serving.size());

        Member authority = serving.stream().filter(Member::chair).findFirst()
                                  .or(() -> serving.stream().filter(Member::viceChair).findFirst())
                                  .orElseThrow(() -> new RuleViolationException("CREDENTIAL_AUTHORITY_UNAVAILABLE",
                                      "Neither the chair nor the vice-chair of the commission can issue the credentials"));

        List<Member> chosen = new ArrayList<>(List.of(authority));
        serving.stream().filter(m -> m != authority && (m.chair() || m.viceChair())).forEach(chosen::add);
        serving.stream().filter(m -> !m.chair() && !m.viceChair()).forEach(chosen::add);

        List<Long> trustees = chosen.stream().limit(TRUSTEE_COUNT).map(Member::memberId).sorted().toList();

        return new Appointment(trustees, authority.memberId(), threshold(trustees.size()), List.copyOf(excluded));
    }
}
