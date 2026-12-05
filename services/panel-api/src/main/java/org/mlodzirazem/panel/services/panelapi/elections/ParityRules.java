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
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

public final class ParityRules {
    public static final String DECLARATION_MISSING = "PARITY_DECLARATION_MISSING";

    private static final Map<BodyKind, Integer> FULL_SEATS = new EnumMap<>(Map.of(
        BodyKind.NATIONAL_BOARD, 7,
        BodyKind.AUDIT_COMMISSION, 5,
        BodyKind.PEER_COURT, 9,
        BodyKind.ELECTORAL_COMMISSION, 5
    ));

    private ParityRules() {
    }

    public static Optional<Integer> fullSeats(BodyKind kind) {
        return Optional.ofNullable(FULL_SEATS.get(kind));
    }

    public static int cap(int seatsFull) {
        if (seatsFull < 1) {
            throw new IllegalArgumentException("The organ has at least one seat");
        }

        return seatsFull / 2 + 1;
    }

    public record Candidate(long candidacyId, int votes, ParityGroup group) {
    }

    public record Remaining(int female, int nonFemale) {
        public int of(ParityGroup group) {
            return group == ParityGroup.FEMALE ? female : nonFemale;
        }
    }

    public enum Outcome {
        ALLOCATED,
        TIE_PENDING
    }

    public record Allocation(
        Outcome outcome,
        List<Candidate> elected,
        List<Candidate> skippedForParity,
        List<Candidate> notElected,
        List<Long> tied,
        int unfilled
    ) {
    }

    public record RemainingAssessment(Remaining remaining, int cap, boolean unreachable) {
    }

    public static RemainingAssessment assessRemaining(int seatsFull, List<ParityGroup> declarations) {
        int female = 0;
        int nonFemale = 0;

        for (ParityGroup group : declarations) {
            if (group == null) {
                throw new RuleViolationException(DECLARATION_MISSING,
                    "A remaining mandate has no parity group: the commission has to enter it");
            }

            if (group == ParityGroup.FEMALE) {
                female++;
            } else {
                nonFemale++;
            }
        }

        int cap = cap(seatsFull);

        return new RemainingAssessment(new Remaining(female, nonFemale), cap, female > cap || nonFemale > cap);
    }

    public static Allocation allocate(
        List<Candidate> candidates,
        Remaining remaining,
        int seats,
        int seatsFull,
        List<Long> tieOrder
    ) {
        int cap = cap(seatsFull);
        Map<ParityGroup, Integer> counts = new EnumMap<>(ParityGroup.class);
        counts.put(ParityGroup.FEMALE, remaining.female());
        counts.put(ParityGroup.NON_FEMALE, remaining.nonFemale());

        List<Candidate> elected = new ArrayList<>();
        List<Candidate> skipped = new ArrayList<>();
        List<Candidate> notElected = new ArrayList<>();
        int left = seats;

        TreeMap<Integer, List<Candidate>> tiers = new TreeMap<>(Comparator.reverseOrder());

        for (Candidate candidate : candidates) {
            if (candidate.votes() <= 0) {
                notElected.add(candidate);
            } else {
                tiers.computeIfAbsent(candidate.votes(), v -> new ArrayList<>()).add(candidate);
            }
        }

        for (List<Candidate> tier : tiers.values()) {
            tier.sort(Comparator.comparingLong(Candidate::candidacyId));

            if (left == 0) {
                notElected.addAll(tier);
                continue;
            }

            List<Candidate> order = tier;
            List<Long> contested = contested(tier, counts, cap, left);

            if (!contested.isEmpty()) {
                if (!tieOrder.containsAll(contested)) {
                    return new Allocation(Outcome.TIE_PENDING, List.copyOf(elected), List.copyOf(skipped),
                        List.copyOf(notElected), contested, left);
                }

                order = new ArrayList<>(tier);
                order.sort(Comparator.comparingInt((Candidate c) -> rank(tieOrder, c.candidacyId()))
                                     .thenComparingLong(Candidate::candidacyId));
            }

            for (Candidate candidate : order) {
                int taken = counts.get(candidate.group());

                if (taken >= cap) {
                    skipped.add(candidate);
                } else if (left == 0) {
                    notElected.add(candidate);
                } else {
                    elected.add(candidate);
                    counts.put(candidate.group(), taken + 1);
                    left--;
                }
            }
        }

        return new Allocation(Outcome.ALLOCATED, List.copyOf(elected), List.copyOf(skipped), List.copyOf(notElected),
            List.of(), left);
    }

    private static List<Long> contested(List<Candidate> tier, Map<ParityGroup, Integer> counts, int cap, int left) {
        if (tier.size() < 2) {
            return List.of();
        }

        Map<ParityGroup, List<Candidate>> byGroup = new LinkedHashMap<>();

        for (Candidate candidate : tier) {
            byGroup.computeIfAbsent(candidate.group(), g -> new ArrayList<>()).add(candidate);
        }

        int admissible = 0;
        boolean cutWithinGroup = false;

        for (Map.Entry<ParityGroup, List<Candidate>> entry : byGroup.entrySet()) {
            int room = Math.max(0, cap - counts.get(entry.getKey()));
            int need = entry.getValue().size();

            admissible += Math.min(need, room);
            cutWithinGroup |= room > 0 && need > room;
        }

        if (admissible <= left && !cutWithinGroup) {
            return List.of();
        }

        List<Long> ids = new ArrayList<>();

        for (Candidate candidate : tier) {
            if (cap - counts.get(candidate.group()) > 0) {
                ids.add(candidate.candidacyId());
            }
        }

        return ids;
    }

    private static int rank(List<Long> tieOrder, long candidacyId) {
        int index = tieOrder.indexOf(candidacyId);

        return index < 0 ? Integer.MAX_VALUE : index;
    }
}
