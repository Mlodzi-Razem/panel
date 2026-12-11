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

export const ELECTION_KINDS = ['GENERAL_ASSEMBLY', 'DISTRICT_ASSEMBLY', 'SUPPLEMENTARY', 'BODY'] as const;
export type ElectionKind = typeof ELECTION_KINDS[number];
export const electionKindSchema = z.enum(ELECTION_KINDS);

export const ELECTION_STATES = [
    'DRAFT', 'NOMINATIONS_OPEN', 'VERIFICATION', 'READY', 'VOTING', 'VOTING_CLOSED', 'RESULT_PUBLISHED', 'CANCELLED',
] as const;
export type ElectionState = typeof ELECTION_STATES[number];
export const electionStateSchema = z.enum(ELECTION_STATES);

export const MANUAL_TARGET_STATES = ['NOMINATIONS_OPEN', 'VERIFICATION', 'READY', 'CANCELLED'] as const;

export const NEXT_STATES: Record<ElectionState, readonly ElectionState[]> = {
    DRAFT: ['NOMINATIONS_OPEN', 'CANCELLED'],
    NOMINATIONS_OPEN: ['VERIFICATION', 'CANCELLED'],
    VERIFICATION: ['READY', 'CANCELLED'],
    READY: ['VOTING', 'CANCELLED'],
    VOTING: ['VOTING_CLOSED'],
    VOTING_CLOSED: ['RESULT_PUBLISHED'],
    RESULT_PUBLISHED: [],
    CANCELLED: [],
};

export const TIE_RULES = ['KKW_DECISION'] as const;
export type TieRule = typeof TIE_RULES[number];
export const tieRuleSchema = z.enum(TIE_RULES);

export const PARITY_GROUPS = ['FEMALE', 'NON_FEMALE'] as const;
export type ParityGroup = typeof PARITY_GROUPS[number];
export const parityGroupSchema = z.enum(PARITY_GROUPS);

export const TRUSTEE_ROLES = ['TRUSTEE', 'CREDENTIAL_AUTHORITY'] as const;
export type TrusteeRole = typeof TRUSTEE_ROLES[number];
export const trusteeRoleSchema = z.enum(TRUSTEE_ROLES);

export const VERIFICATION_DECISIONS = ['ACCEPTED', 'REJECTED'] as const;
export type VerificationDecision = typeof VERIFICATION_DECISIONS[number];
export const verificationDecisionSchema = z.enum(VERIFICATION_DECISIONS);

export const RESULT_STATUSES = ['TIE_PENDING', 'COMPUTED', 'APPROVED'] as const;
export type ResultStatus = typeof RESULT_STATUSES[number];
export const resultStatusSchema = z.enum(RESULT_STATUSES);

export const BALLOT_MODES = ['PLURALITY', 'ACCEPTANCE'] as const;
export type BallotMode = typeof BALLOT_MODES[number];
export const ballotModeSchema = z.enum(BALLOT_MODES);

export const RESULT_OUTCOMES = ['ELECTED', 'SKIPPED_PARITY', 'NOT_ELECTED', 'REJECTED_BY_VOTERS'] as const;
export type ResultOutcome = typeof RESULT_OUTCOMES[number];
export const resultOutcomeSchema = z.enum(RESULT_OUTCOMES);

export const FUNCTION_WARNING_CODES = [
    'TERM_LIMIT_EXCEEDED',
    'SINGLE_PERSON_EXEMPTION_LOST',
    'FULL_LEGAL_CAPACITY_REQUIRED',
    'DISTRICT_BOARD_SIZE_EXCEEDS_STATUTE',
] as const;
export type FunctionWarningCode = typeof FUNCTION_WARNING_CODES[number];
export const functionWarningCodeSchema = z.enum(FUNCTION_WARNING_CODES);

export const electionScheduleSchema = z.object({
    nominationsOpenAt: z.string().nullish(),
    nominationsCloseAt: z.string().nullish(),
    verificationDeadlineAt: z.string().nullish(),
    votingOpenAt: z.string().nullish(),
    votingCloseAt: z.string().nullish(),
    resultsAnnouncementAt: z.string().nullish(),
    campaignEndAt: z.string().nullish(),
    nominationsOnAnnouncement: z.boolean().optional(),
});
export type ElectionSchedule = z.infer<typeof electionScheduleSchema>;

export const electionParametersSchema = z.object({
    targetBodyId: z.number(),
    seatsToFill: z.number(),
    seatsFull: z.number(),
    rollDate: z.string(),
    blankVote: z.boolean(),
    tieRule: tieRuleSchema,
    minTurnoutPercent: z.number().nullish(),
    setAt: z.string(),
});
export type ElectionParameters = z.infer<typeof electionParametersSchema>;

export const electionSchema = z.object({
    id: z.number(),
    title: z.string(),
    kind: electionKindSchema,
    districtBodyId: z.number().nullish(),
    kkwBodyId: z.number(),
    decisionReference: z.string(),
    state: electionStateSchema,
    schedule: electionScheduleSchema,
    trusteeThreshold: z.number(),
    beleniosUuid: z.string().nullish(),
    electionFingerprint: z.string().nullish(),
    createdAt: z.string(),
    parameters: electionParametersSchema.nullish(),
    ballotMode: ballotModeSchema.nullish(),
});
export type Election = z.infer<typeof electionSchema>;

export const electionQuestionSchema = z.object({
    id: z.number(),
    ordinal: z.number(),
    title: z.string(),
    bodyId: z.number().nullish(),
    bodyName: z.string().nullish(),
    memberTypeId: z.number().nullish(),
    seats: z.number(),
    minChoices: z.number(),
    maxChoices: z.number(),
});
export type ElectionQuestion = z.infer<typeof electionQuestionSchema>;

export const electionTrusteeSchema = z.object({
    memberId: z.number(),
    memberName: z.string(),
    role: trusteeRoleSchema,
});
export type ElectionTrustee = z.infer<typeof electionTrusteeSchema>;

export const accessSchema = z.object({
    canRead: z.boolean(),
    canManage: z.boolean(),
    commission: z.boolean(),
    participant: z.boolean().default(false),
});
export type Access = z.infer<typeof accessSchema>;

export const rollSummarySchema = z.object({
    policyCode: z.string(),
    decisionReference: z.string(),
    entriesCount: z.number(),
    frozenAt: z.string(),
});
export type RollSummary = z.infer<typeof rollSummarySchema>;

export const ROLL_EXCLUSION_REASONS = [
    'NOT_ORDINARY', 'NOT_ACTIVE', 'SUSPENDED', 'ARREARS', 'NO_DISTRICT', 'TEST_ALLOWLIST',
] as const;

const rollPreviewVoterSchema = z.object({
    memberId: z.number(),
    memberNumber: z.string().nullish(),
    name: z.string(),
});

export const rollPreviewSchema = z.object({
    asOf: z.string(),
    rollDate: z.string().nullish(),
    rollDateInFuture: z.boolean(),
    eligibleCount: z.number(),
    excludedCount: z.number(),
    eligible: z.array(rollPreviewVoterSchema),
    excluded: z.array(rollPreviewVoterSchema.extend({reasons: z.array(z.string())})),
    missingAddress: z.array(rollPreviewVoterSchema),
});
export type RollPreview = z.infer<typeof rollPreviewSchema>;

export const timelineSchema = z.object({
    silenceFrom: z.string().nullish(),
    silenceUntil: z.string().nullish(),
    resultDeadline: z.string().nullish(),
    appealsUntil: z.string().nullish(),
    rulingUntil: z.string().nullish(),
});
export type ElectionTimeline = z.infer<typeof timelineSchema>;

export const electionDetailSchema = z.object({
    election: electionSchema,
    questions: z.array(electionQuestionSchema),
    trustees: z.array(electionTrusteeSchema),
    access: accessSchema,
    roll: rollSummarySchema.nullish(),
    timeline: timelineSchema,
    setupSteps: z.array(z.string()),
    votingUrl: z.string().nullish(),
});
export type ElectionDetail = z.infer<typeof electionDetailSchema>;

export const candidacyWarningSchema = z.object({
    code: z.string(),
    bodyId: z.number().nullish(),
    bodyName: z.string().nullish(),
});
export type CandidacyWarning = z.infer<typeof candidacyWarningSchema>;

export const candidacySchema = z.object({
    id: z.number(),
    electionId: z.number(),
    questionId: z.number(),
    candidateMemberId: z.number(),
    candidateName: z.string(),
    submittedByMemberId: z.number(),
    submittedAt: z.string(),
    consentAt: z.string().nullish(),
    warnings: z.array(candidacyWarningSchema),
    decision: verificationDecisionSchema.nullish(),
    decidedAt: z.string().nullish(),
    decisionReference: z.string().nullish(),
    decisionReason: z.string().nullish(),
    parityGroup: parityGroupSchema.nullish(),
    withdrawnAt: z.string().nullish(),
    withdrawalReason: z.string().nullish(),
});
export type Candidacy = z.infer<typeof candidacySchema>;

export const parityOverviewSchema = z.object({
    seatsFull: z.number(),
    cap: z.number(),
    remainingFemale: z.number(),
    remainingNonFemale: z.number(),
    membersWithoutDeclaration: z.array(z.number()),
    unreachable: z.boolean(),
});
export type ParityOverview = z.infer<typeof parityOverviewSchema>;

export const mandateParitySchema = z.object({
    membershipId: z.number(),
    memberId: z.number(),
    group: parityGroupSchema,
    source: z.string(),
    candidacyId: z.number().nullish(),
    decisionReference: z.string().nullish(),
    reason: z.string().nullish(),
    declaredAt: z.string(),
});
export type MandateParity = z.infer<typeof mandateParitySchema>;

export const electionEventSchema = z.object({
    id: z.number(),
    type: z.string(),
    actorMemberId: z.number().nullish(),
    actorName: z.string().nullish(),
    fields: z.array(z.string()),
    reason: z.string().nullish(),
    decisionReference: z.string().nullish(),
    createdAt: z.string(),
});
export type ElectionEvent = z.infer<typeof electionEventSchema>;

export const resultEntrySchema = z.object({
    candidacyId: z.number(),
    memberId: z.number(),
    candidateName: z.string(),
    votes: z.number(),
    group: parityGroupSchema,
    outcome: resultOutcomeSchema,
    votesFor: z.number().nullish(),
    votesAgainst: z.number().nullish(),
    votesAbstain: z.number().nullish(),
});
export type ResultEntry = z.infer<typeof resultEntrySchema>;

export const electionResultSchema = z.object({
    status: resultStatusSchema,
    electionId: z.number(),
    questionId: z.number(),
    seatsToFill: z.number(),
    seatsFull: z.number(),
    parityCap: z.number(),
    unfilled: z.number(),
    blankVotes: z.number().nullish(),
    votedCount: z.number().nullish(),
    rollSize: z.number().nullish(),
    quorumMet: z.boolean(),
    entries: z.array(resultEntrySchema),
    tied: z.array(z.number()),
    approvedAt: z.string().nullish(),
    approvalDecisionReference: z.string().nullish(),
    termStart: z.string().nullish(),
    ballotMode: ballotModeSchema.nullish(),
});
export type ElectionResult = z.infer<typeof electionResultSchema>;

export const turnoutSchema = z.object({
    voted: z.number(),
    rollSize: z.number(),
});
export type Turnout = z.infer<typeof turnoutSchema>;

export const participantTaskKinds = ['TRUSTEE_KEYS', 'TRUSTEE_DECRYPTION'] as const;

export const participationSchema = z.object({
    progress: z.object({
        trusteesReady: z.boolean(),
        credentialsReady: z.boolean(),
    }).nullish(),
    tasks: z.array(z.object({
        kind: z.enum(participantTaskKinds),
        url: z.string(),
        done: z.boolean(),
    })),
});
export type Participation = z.infer<typeof participationSchema>;

export type CreateElectionInput = {
    title?: string;
    kind: ElectionKind;
    districtBodyId?: number;
    kkwBodyId?: number;
    decisionReference?: string;
};

export type UpdateElectionInput = {
    title?: string;
    districtBodyId?: number;
    clearDistrict?: boolean;
    decisionReference?: string;
};

export type ScheduleInput = ElectionSchedule & {
    reason?: string;
    decisionReference?: string;
};

export type TransitionInput = {
    target: ElectionState;
    reason?: string;
    decisionReference?: string;
};

export type CandidacyInput = {
    questionId: number;
    candidateMemberId: number;
    parityGroup?: ParityGroup;
};

export type VerificationInput = {
    decision: VerificationDecision;
    decisionReference?: string;
    reason?: string;
};

export type ParametersInput = {
    targetBodyId?: number;
    seatsToFill?: number;
    seatsFull?: number;
    rollDate?: string;
    blankVote?: boolean;
    tieRule?: TieRule;
    minTurnoutPercent?: number;
    reason?: string;
    decisionReference?: string;
};

export type ParityDeclarationInput = {
    membershipId: number;
    group: ParityGroup;
    decisionReference?: string;
    reason?: string;
};

export type TieResolutionInput = {
    orderedCandidacyIds: number[];
    decisionReference?: string;
    reason?: string;
};

export type ApprovalInput = {
    decisionReference?: string;
    termStart?: string;
    confirmedWarnings?: FunctionWarningCode[];
};

export const ELECTIONS_PERMISSIONS = {
    read: 'ELECTIONS_READ',
    manage: 'ELECTIONS_MANAGE',
    trustee: 'ELECTIONS_TRUSTEE',
} as const;

// e-KKW workflow fields, sharing the native election schemas.
export const scheduleFields = ['nominationsOpenAt','nominationsCloseAt','campaignEndAt','votingOpenAt','votingCloseAt'] as const;
export const groups = PARITY_GROUPS;
export const kinds = ELECTION_KINDS;
export const states = ELECTION_STATES;
export const scheduleSchema = electionScheduleSchema;
export const questionSchema = electionQuestionSchema;
