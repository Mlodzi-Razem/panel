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

"use server";

import { revalidatePath } from "next/cache";
import { denyUnlessSignedIn, fail } from "@/app/actions/common";
import * as api from "@/panel-api/elections/elections";
import type {
    ApprovalInput,
    Candidacy,
    CandidacyInput,
    CreateElectionInput,
    Election,
    ElectionResult,
    ElectionTrustee,
    ElectionQuestion,
    MandateParity,
    ParametersInput,
    ParityDeclarationInput,
    QuestionInput,
    RollSummary,
    ScheduleInput,
    TieResolutionInput,
    TransitionInput,
    UpdateElectionInput,
    VerificationInput,
} from "@/panel-api/elections/types";
import type { ActionResult, ApiResult } from "@/panel-api/members/types";

async function run<T>(electionId: number | null, call: () => Promise<ApiResult<T>>): Promise<ActionResult<T>> {
    const denied = await denyUnlessSignedIn();
    if (denied) {
        return denied;
    }
    const result = await call();
    if (!result.ok) {
        return fail(result.error);
    }
    revalidatePath('/wybory');
    if (electionId !== null) {
        revalidatePath(`/wybory/${electionId}`);
    }
    return {ok: true, data: result.data};
}

export async function createElectionAction(input: CreateElectionInput): Promise<ActionResult<Election>> {
    const result = await run(null, () => api.createElection(input));
    return result.ok ? {...result, redirectTo: `/wybory/${result.data?.id}`} : result;
}

export async function updateElectionAction(id: number, input: UpdateElectionInput): Promise<ActionResult<Election>> {
    return run(id, () => api.updateElection(id, input));
}

export async function putScheduleAction(id: number, input: ScheduleInput): Promise<ActionResult<Election>> {
    return run(id, () => api.putSchedule(id, input));
}

export async function putQuestionsAction(id: number, input: QuestionInput[]): Promise<ActionResult<ElectionQuestion[]>> {
    return run(id, () => api.putQuestions(id, input));
}

export async function putParametersAction(id: number, input: ParametersInput): Promise<ActionResult<Election>> {
    return run(id, () => api.putParameters(id, input));
}

export async function transitionElectionAction(id: number, input: TransitionInput): Promise<ActionResult<Election>> {
    return run(id, () => api.transitionElection(id, input));
}

export async function freezeRollAction(id: number, decisionReference: string): Promise<ActionResult<RollSummary>> {
    return run(id, () => api.freezeRoll(id, decisionReference));
}

export async function declareParityAction(
    electionId: number,
    input: ParityDeclarationInput,
): Promise<ActionResult<MandateParity>> {
    return run(electionId, () => api.declareParity(input));
}

export async function submitCandidacyAction(id: number, input: CandidacyInput): Promise<ActionResult<Candidacy>> {
    return run(id, () => api.submitCandidacy(id, input));
}

export async function consentCandidacyAction(id: number, candidacyId: number): Promise<ActionResult<Candidacy>> {
    return run(id, () => api.consentCandidacy(id, candidacyId));
}

export async function verifyCandidacyAction(
    id: number,
    candidacyId: number,
    input: VerificationInput,
): Promise<ActionResult<Candidacy>> {
    return run(id, () => api.verifyCandidacy(id, candidacyId, input));
}

export async function putTrusteesAction(id: number, memberIds: number[]): Promise<ActionResult<ElectionTrustee[]>> {
    return run(id, () => api.putTrustees(id, memberIds));
}

export async function appointTrusteesAction(id: number): Promise<ActionResult<ElectionTrustee[]>> {
    return run(id, () => api.appointTrustees(id));
}

export async function beleniosSetupAction(id: number): Promise<ActionResult<Election>> {
    return run(id, () => api.beleniosSetup(id));
}

export async function beleniosSyncAction(id: number): Promise<ActionResult<Election>> {
    return run(id, () => api.beleniosSync(id));
}

export async function beleniosTallyAction(id: number): Promise<ActionResult<Election>> {
    return run(id, () => api.beleniosTally(id));
}

export async function beleniosResultAction(id: number): Promise<ActionResult<ElectionResult>> {
    return run(id, () => api.beleniosResult(id));
}

export async function resolveTieAction(id: number, input: TieResolutionInput): Promise<ActionResult<null>> {
    return run(id, () => api.resolveTie(id, input));
}

export async function approveResultAction(id: number, input: ApprovalInput): Promise<ActionResult<ElectionResult>> {
    return run(id, () => api.approveResult(id, input));
}
