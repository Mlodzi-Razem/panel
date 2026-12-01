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

package org.mlodzirazem.panel.services.panelapi.fees;

import java.time.YearMonth;
import java.util.List;

public interface AdjustmentService {
    AdjustmentDetails grant(long actorMemberId, NewAdjustment adjustment);

    AdjustmentDetails revoke(long actorMemberId, long adjustmentId);

    AdjustmentDetails revoke(long actorMemberId, long adjustmentId, YearMonth from);

    List<AdjustmentView> adjustmentsOf(long memberId);

    List<AdjustmentDetails> detailsOf(long memberId);
}
