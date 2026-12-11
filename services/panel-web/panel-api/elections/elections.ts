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

import * as z from "zod";
import { getPanelServerSession } from "@/auth/authOptions";
import FetchPanelApiClient from "@/panel-api/FetchPanelApiClient";
import { apiCall } from "@/panel-api/members/client";
import type { ApiResult } from "@/panel-api/members/types";
import {
    ApprovalInput,
    Candidacy,
    CandidacyInput,
    candidacySchema,
    CreateElectionInput,
    Election,
    ElectionDetail,
    electionDetailSchema,
    ElectionEvent,
    electionEventSchema,
    ElectionResult,
    electionResultSchema,
    electionSchema,
    ElectionTrustee,
    electionTrusteeSchema,
    MandateParity,
    mandateParitySchema,
    ParametersInput,
    ParityDeclarationInput,
    ParityOverview,
    parityOverviewSchema,
    Participation,
    participationSchema,
    RollPreview,
    rollPreviewSchema,
    RollSummary,
    rollSummarySchema,
    ScheduleInput,
    TieResolutionInput,
    TransitionInput,
    Turnout,
    turnoutSchema,
    UpdateElectionInput,
    VerificationInput,
} from "@/panel-api/elections/types";

const base = (id: number) => `/elections/${id}`;

export const listElections = (): Promise<ApiResult<Election[]>> =>
    apiCall({method: 'GET', path: '/elections'}, z.array(electionSchema));

export const getElection = (id: number): Promise<ApiResult<ElectionDetail>> =>
    apiCall({method: 'GET', path: base(id)}, electionDetailSchema);

export const createElection = (body: CreateElectionInput): Promise<ApiResult<Election>> =>
    apiCall({method: 'POST', path: '/elections', body}, electionSchema);

export const updateElection = (id: number, body: UpdateElectionInput): Promise<ApiResult<Election>> =>
    apiCall({method: 'PATCH', path: base(id), body}, electionSchema);

export const putSchedule = (id: number, body: ScheduleInput): Promise<ApiResult<Election>> =>
    apiCall({method: 'PUT', path: `${base(id)}/schedule`, body}, electionSchema);


export const putTrustees = (id: number, memberIds: number[]): Promise<ApiResult<ElectionTrustee[]>> =>
    apiCall({method: 'PUT', path: `${base(id)}/trustees`, body: {memberIds}}, z.array(electionTrusteeSchema));

export const appointTrustees = (id: number): Promise<ApiResult<ElectionTrustee[]>> =>
    apiCall({method: 'POST', path: `${base(id)}/trustees/appointment`, body: {}}, z.array(electionTrusteeSchema));

export const transitionElection = (id: number, body: TransitionInput): Promise<ApiResult<Election>> =>
    apiCall({method: 'POST', path: `${base(id)}/transitions`, body}, electionSchema);

export const listCandidacies = (id: number): Promise<ApiResult<Candidacy[]>> =>
    apiCall({method: 'GET', path: `${base(id)}/candidacies`}, z.array(candidacySchema));

export const submitCandidacy = (id: number, body: CandidacyInput): Promise<ApiResult<Candidacy>> =>
    apiCall({method: 'POST', path: `${base(id)}/candidacies`, body}, candidacySchema);

export const consentCandidacy = (id: number, candidacyId: number): Promise<ApiResult<Candidacy>> =>
    apiCall({method: 'POST', path: `${base(id)}/candidacies/${candidacyId}/consent`, body: {}}, candidacySchema);

export const verifyCandidacy = (id: number, candidacyId: number, body: VerificationInput): Promise<ApiResult<Candidacy>> =>
    apiCall({method: 'POST', path: `${base(id)}/candidacies/${candidacyId}/verification`, body}, candidacySchema);

export const listElectionEvents = (id: number): Promise<ApiResult<ElectionEvent[]>> =>
    apiCall({method: 'GET', path: `${base(id)}/events`}, z.array(electionEventSchema));

export const putParameters = (id: number, body: ParametersInput): Promise<ApiResult<Election>> =>
    apiCall({method: 'PUT', path: `${base(id)}/parameters`, body}, electionSchema);

export const freezeRoll = (id: number, decisionReference: string): Promise<ApiResult<RollSummary>> =>
    apiCall({method: 'POST', path: `${base(id)}/roll`, body: {decisionReference}}, rollSummarySchema);

export const getRollPreview = (id: number): Promise<ApiResult<RollPreview>> =>
    apiCall({method: 'GET', path: `${base(id)}/roll/preview`}, rollPreviewSchema);

export const getParity = (id: number): Promise<ApiResult<ParityOverview>> =>
    apiCall({method: 'GET', path: `${base(id)}/parity`}, parityOverviewSchema);

export const listParityDeclarations = (bodyId: number): Promise<ApiResult<MandateParity[]>> =>
    apiCall({method: 'GET', path: '/elections/parity-declarations', query: {bodyId}}, z.array(mandateParitySchema));

export const declareParity = (body: ParityDeclarationInput): Promise<ApiResult<MandateParity>> =>
    apiCall({method: 'POST', path: '/elections/parity-declarations', body}, mandateParitySchema);

export const getElectionResult = (id: number): Promise<ApiResult<ElectionResult | null>> =>
    apiCall({method: 'GET', path: `${base(id)}/result`}, electionResultSchema.nullable());

export const resolveTie = (id: number, body: TieResolutionInput): Promise<ApiResult<null>> =>
    apiCall({method: 'POST', path: `${base(id)}/result/tie-resolution`, body}, z.null());

export const approveResult = (id: number, body: ApprovalInput): Promise<ApiResult<ElectionResult>> =>
    apiCall({method: 'POST', path: `${base(id)}/result/approval`, body}, electionResultSchema);

export const beleniosSetup = (id: number): Promise<ApiResult<Election>> =>
    apiCall({method: 'POST', path: `${base(id)}/belenios/setup`, body: {}}, electionSchema);

export const beleniosSync = (id: number): Promise<ApiResult<Election>> =>
    apiCall({method: 'POST', path: `${base(id)}/belenios/sync`, body: {}}, electionSchema);

export const beleniosTally = (id: number): Promise<ApiResult<Election>> =>
    apiCall({method: 'POST', path: `${base(id)}/belenios/tally`, body: {}}, electionSchema);

export const beleniosResult = (id: number): Promise<ApiResult<ElectionResult>> =>
    apiCall({method: 'POST', path: `${base(id)}/belenios/result`, body: {}}, electionResultSchema);

export const getBeleniosTurnout = (id: number): Promise<ApiResult<Turnout>> =>
    apiCall({method: 'GET', path: `${base(id)}/belenios/turnout`}, turnoutSchema);

export const getBeleniosParticipation = (id: number): Promise<ApiResult<Participation>> =>
    apiCall({method: 'GET', path: `${base(id)}/belenios/participation`}, participationSchema);

export async function fetchElectionProtocol(electionId: number): Promise<Response> {
    const session = await getPanelServerSession();
    if (!session?.user?.id) {
        return new Response(null, {status: 401});
    }
    try {
        return await new FetchPanelApiClient().callApi({
            url: `/elections/${electionId}/protocol`,
            method: 'GET',
            headers: {'Accept': 'application/pdf'},
        }, {user: session.user, cache: 'no-store'});
    } catch {
        return new Response(null, {status: 503});
    }
}

const keyConfirmationSchema=z.array(z.object({memberId:z.number(),confirmedAt:z.string()}));
export const getKeyConfirmations=(id:number)=>apiCall({method:'GET',path:`${base(id)}/trustees/key-confirmations`},keyConfirmationSchema);
export const confirmTrusteeKey=(id:number)=>apiCall({method:'POST',path:`${base(id)}/trustees/key-confirmations`,body:{}},keyConfirmationSchema);
