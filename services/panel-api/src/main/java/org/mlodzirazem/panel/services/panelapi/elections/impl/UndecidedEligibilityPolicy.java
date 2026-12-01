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

import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;
import org.mlodzirazem.panel.services.panelapi.elections.Election;
import org.mlodzirazem.panel.services.panelapi.elections.EligibilityPolicy;
import org.mlodzirazem.panel.services.panelapi.elections.EligibleVoter;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

@Component
class UndecidedEligibilityPolicy implements EligibilityPolicy {
    static final String CODE = "UNDECIDED";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public List<EligibleVoter> eligibleVoters(Election election, LocalDate asOf) {
        throw new RuleViolationException("ELIGIBILITY_NOT_DECIDED",
            "The eligibility rules for the electoral roll are not decided yet");
    }
}
