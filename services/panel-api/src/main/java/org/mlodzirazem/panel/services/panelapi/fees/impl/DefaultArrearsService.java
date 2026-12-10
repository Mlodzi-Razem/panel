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

package org.mlodzirazem.panel.services.panelapi.fees.impl;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.fees.Arrears;
import org.mlodzirazem.panel.services.panelapi.fees.ArrearsService;
import org.mlodzirazem.panel.services.panelapi.fees.DistrictScope;
import org.mlodzirazem.panel.services.panelapi.fees.MemberArrears;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.fee.AdjustmentKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.fee.DueStatus;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.fee.TFeeAdjustment;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.fee.TFeeAdjustmentRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.fee.TFeeDue;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.fee.TFeeDueRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.fee.TFeePayment;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.fee.TFeePaymentAllocation;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.fee.TFeePaymentAllocationRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.AffiliationKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.MemberStatus;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMemberDistrictAffiliationRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMemberRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
class DefaultArrearsService implements ArrearsService {
    private static final ZoneId WARSAW = ZoneId.of("Europe/Warsaw");

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    private static final int BATCH = 1000;

    private final TFeeDueRepository dues;
    private final TFeePaymentAllocationRepository allocations;
    private final TFeeAdjustmentRepository adjustments;
    private final TMemberRepository members;
    private final TMemberDistrictAffiliationRepository affiliations;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public Arrears of(long memberId, LocalDate on) {
        if (on.isBefore(LocalDate.now(clock.withZone(WARSAW)))) {
            return historical(memberId, on);
        }

        List<TFeeDue> open = dues.findByMemberIdAndStatusOrderByDueMonthAsc(memberId, DueStatus.OPEN);

        if (open.isEmpty()) {
            return Arrears.none(on);
        }

        Map<Long, BigDecimal> paid = FeeReader.sums(allocations.sumByDueForMember(memberId));
        List<TFeeAdjustment> deferrals = adjustments.findByMemberIdAndKind(memberId, AdjustmentKind.DEFERRAL);

        return compute(open, paid, deferrals, on);
    }

    private Arrears historical(long memberId, LocalDate on) {
        List<TFeeDue> billable = dues.findByMemberIdOrderByDueMonthAsc(memberId)
                                     .stream()
                                     .filter(d -> d.getStatus() != DueStatus.CANCELLED)
                                     .toList();

        if (billable.isEmpty()) {
            return Arrears.none(on);
        }

        Map<Long, BigDecimal> paid = new HashMap<>();

        for (TFeePaymentAllocation allocation : allocations.findByMemberId(memberId)) {
            TFeePayment payment = allocation.getPayment();

            if (payment.getReversedAt() == null && !payment.getPaidOn().isAfter(on)) {
                paid.merge(allocation.getDue().getId(), allocation.getAmount(), BigDecimal::add);
            }
        }

        List<TFeeDue> open = billable.stream()
                                     .filter(d -> paid.getOrDefault(d.getId(), ZERO).compareTo(d.getAmount()) < 0)
                                     .toList();

        return open.isEmpty() ? Arrears.none(on)
            : compute(open, paid, adjustments.findByMemberIdAndKind(memberId, AdjustmentKind.DEFERRAL), on);
    }

    private static Arrears compute(List<TFeeDue> open, Map<Long, BigDecimal> paid, List<TFeeAdjustment> deferrals,
                                   LocalDate on) {
        LocalDate since = null;
        int overdue = 0;
        int justified = 0;
        BigDecimal overdueAmount = ZERO;
        BigDecimal justifiedAmount = ZERO;

        for (TFeeDue due : open) {
            YearMonth month = Months.of(due.getDueMonth());
            LocalDate dueDate = month.atEndOfMonth();

            if (!on.isAfter(dueDate)) {
                continue;
            }

            BigDecimal outstanding = due.getAmount().subtract(paid.getOrDefault(due.getId(), ZERO));
            LocalDate effective = dueDate;
            boolean deferred = false;

            for (TFeeAdjustment deferral : deferrals) {
                if (deferral.coversMonth(month)) {
                    deferred = true;
                    YearMonth last = deferral.lastCoveredMonth();
                    LocalDate end = last == null ? LocalDate.MAX : last.atEndOfMonth();
                    effective = end.isAfter(effective) ? end : effective;
                }
            }

            if (deferred && !on.isAfter(effective)) {
                justified++;
                justifiedAmount = justifiedAmount.add(outstanding);
            } else {
                overdue++;
                overdueAmount = overdueAmount.add(outstanding);
                since = since == null || effective.isBefore(since) ? effective : since;
            }
        }

        return Arrears.of(since, on, overdue, overdueAmount, justified, justifiedAmount);
    }

    @Override
    @Transactional(readOnly = true)
    public Arrears of(long memberId) {
        return of(memberId, LocalDate.now(clock.withZone(WARSAW)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<MemberArrears> longerThan(int months, DistrictScope scope, LocalDate on) {
        YearMonth latestMonth = YearMonth.from(on.minusMonths(months));
        List<Long> candidates = dues.findMemberIdsWithDuesUpTo(DueStatus.OPEN, latestMonth.atDay(1));

        if (candidates.isEmpty()) {
            return List.of();
        }

        Map<Long, Long> districtByMember = new HashMap<>();
        affiliations.findActiveByMemberIdIn(candidates, on).stream()
                    .filter(a -> a.getKind() == AffiliationKind.PRIMARY)
                    .forEach(a -> districtByMember.put(a.getMember().getId(), a.getDistrict().getId()));

        Map<Long, TMember> candidateMembers = new HashMap<>();
        members.findAllById(candidates).forEach(m -> candidateMembers.put(m.getId(), m));

        List<Long> relevant = candidates.stream()
                                        .filter(id -> candidateMembers.get(id) != null
                                            && candidateMembers.get(id).getStatus() != MemberStatus.REMOVED)
                                        .filter(id -> scope.includes(districtByMember.get(id)))
                                        .toList();
        Batch batch = loadBatch(relevant);

        return candidates.stream()
                         .filter(id -> candidateMembers.get(id) != null
                             && candidateMembers.get(id).getStatus() != MemberStatus.REMOVED)
                         .filter(id -> scope.includes(districtByMember.get(id)))
                         .map(id -> new MemberArrears(id, districtByMember.get(id), batch.of(id, on)))
                         .filter(m -> m.arrears().longerThan(months))
                         .sorted(Comparator.comparing((MemberArrears m) -> m.arrears().since())
                                           .thenComparing(MemberArrears::memberId))
                         .toList();
    }

    private Batch loadBatch(List<Long> ids) {
        Map<Long, List<TFeeDue>> open = new HashMap<>();
        Map<Long, BigDecimal> paid = new HashMap<>();
        Map<Long, List<TFeeAdjustment>> deferrals = new HashMap<>();

        for (int from = 0; from < ids.size(); from += BATCH) {
            List<Long> chunk = ids.subList(from, Math.min(ids.size(), from + BATCH));

            dues.findByMemberIdInAndStatusOrderByDueMonthAsc(chunk, DueStatus.OPEN)
                .forEach(d -> open.computeIfAbsent(d.getMember().getId(), k -> new ArrayList<>()).add(d));
            paid.putAll(FeeReader.sums(allocations.sumByDueForMembers(chunk, DueStatus.OPEN)));
            adjustments.findByMemberIdInAndKind(chunk, AdjustmentKind.DEFERRAL)
                       .forEach(a -> deferrals.computeIfAbsent(a.getMember().getId(), k -> new ArrayList<>()).add(a));
        }

        return new Batch(open, paid, deferrals);
    }

    private record Batch(Map<Long, List<TFeeDue>> open, Map<Long, BigDecimal> paid,
                         Map<Long, List<TFeeAdjustment>> deferrals) {
        Arrears of(long memberId, LocalDate on) {
            List<TFeeDue> dues = open.getOrDefault(memberId, List.of());

            return dues.isEmpty() ? Arrears.none(on)
                : compute(dues, paid, deferrals.getOrDefault(memberId, List.of()), on);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<MemberArrears> longerThan(int months, DistrictScope scope) {
        return longerThan(months, scope, LocalDate.now(clock.withZone(WARSAW)));
    }
}
