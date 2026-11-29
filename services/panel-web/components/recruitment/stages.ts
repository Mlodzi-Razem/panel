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

import { CaseDetail, CaseStatus, CaseEvent } from "@/panel-api/members/recruitment";

/**
 * The display order of the stages on the case page. This is presentation only: which moves are open from the
 * current stage still comes from GET /recruitment-cases/{id}/transitions (the server owns the state machine).
 * Side stages sit next to the stage they branch from and are shown only when the case is, or was, there.
 */
const MAIN_PATH: CaseStatus[] = [
    "NEW", "IN_PROGRESS", "AWAITING_DECLARATION", "DECLARATION_RECEIVED", "PROBATION", "ZO_RECOMMENDED",
    "ZK_VOTING", "ACCEPTED",
];

const SIDE_STAGES: Partial<Record<CaseStatus, CaseStatus>> = {
    NO_CONTACT: "IN_PROGRESS",
    PROBATION_EXTENDED: "PROBATION",
};

export type StageState = "done" | "current" | "upcoming" | "skipped";

export type Stage = {
    status: CaseStatus;
    state: StageState;
    /** ISO date or date-time; null when the case history does not tell. */
    date: string | null;
};

function payloadTarget(event: CaseEvent): string | null {
    if (event.eventType !== "STATUS_CHANGED" || !event.payload || typeof event.payload !== "object") {
        return null;
    }
    const to = (event.payload as Record<string, unknown>)["to"];
    return typeof to === "string" ? to : null;
}

/** When the case reached the stage: the status-change event naming it, else what the case record itself holds. */
function stageDate(status: CaseStatus, detail: CaseDetail): string | null {
    const moved = detail.events.find(event => payloadTarget(event) === status);
    if (moved) {
        return moved.createdAt;
    }

    const byType = (type: CaseEvent["eventType"]) => detail.events.find(event => event.eventType === type)?.createdAt;

    switch (status) {
        case "NEW":
            return detail.createdAt;
        case "DECLARATION_RECEIVED":
            return detail.declarationReceivedOn ?? null;
        case "PROBATION":
            return byType("ZK_NOTIFIED_PROBATION_START") ?? null;
        case "ZO_RECOMMENDED":
            return detail.zoRecommendedOn ?? null;
        case "ZK_VOTING":
            return byType("VOTE_STARTED") ?? null;
        case "ACCEPTED":
            return detail.acceptedOn ?? null;
        case "REJECTED":
            return detail.closedAt ?? null;
        default:
            return null;
    }
}

/** The stages to draw for the case, each with its state (done / current / upcoming / skipped) and date. */
export function buildStages(detail: CaseDetail): Stage[] {
    const visited = new Set(detail.events.map(payloadTarget).filter((to): to is string => to !== null));
    const sequence: CaseStatus[] = [];

    for (const status of MAIN_PATH) {
        sequence.push(status);
        for (const [side, anchor] of Object.entries(SIDE_STAGES) as [CaseStatus, CaseStatus][]) {
            if (anchor === status && (detail.status === side || visited.has(side))) {
                sequence.push(side);
            }
        }
    }

    const rejected = detail.status === "REJECTED";
    if (rejected) {
        // a rejected case leaves the main path: the last stage is the rejection itself
        sequence.pop();
        sequence.push("REJECTED");
    }

    const currentIndex = sequence.indexOf(detail.status);

    return sequence.map((status, index): Stage => {
        const date = stageDate(status, detail);

        if (index === currentIndex) {
            return {status, state: "current", date};
        }
        if (index < currentIndex) {
            // before a rejection, only the stages the case really went through count as done
            const reached = !rejected || date !== null || visited.has(status);
            return {status, state: reached ? "done" : "skipped", date};
        }
        return {status, state: "upcoming", date: null};
    });
}
