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

export const electionErrorsEn = {
    BELENIOS_DISABLED: "The voting system is not enabled.",
    BELENIOS_RESULT_MALFORMED: "The voting system returned an unreadable result.",
    BELENIOS_SETUP_DEFECTIVE: "The voting system setup is defective.",
    BLANK_VOTE_REQUIRED: "A blank vote is required for this election.",
    CANDIDACY_ALREADY_DECIDED: "The candidacy has already been decided.",
    CANDIDACY_EXISTS: "This person is already a candidate in this question.",
    CANDIDACY_SELF_ONLY: "Only the candidate can submit the candidacy.",
    CANDIDATE_CONSENT_MISSING: "The candidate has not given consent.",
    CANDIDATE_NOT_ELIGIBLE: "This person cannot stand in this election.",
    CHANGE_REASON_REQUIRED: "A reason for the change is required.",
    CHOICES_INVALID: "The number of choices is invalid.",
    CONSENT_ALREADY_RECORDED: "Consent has already been recorded.",
    CREDENTIAL_AUTHORITY_UNAVAILABLE: "The credential authority is not available.",
    DECISION_REQUIRED: "A decision is required.",
    DISTRICT_INVALID: "The district is invalid.",
    DISTRICT_NOT_ALLOWED: "A district cannot be set for this kind of election.",
    DISTRICT_REQUIRED: "The district is required.",
    ELECTION_NOT_ACCEPTING_NOMINATIONS: "The election is not accepting nominations.",
    ELECTION_NOT_CLOSED: "Voting has not closed yet.",
    ELECTION_NOT_DRAFT: "This change is possible only in a draft.",
    ELECTION_NOT_IN_VERIFICATION: "The election is not in verification.",
    ELECTION_NOT_READY: "The election is not ready.",
    ELECTION_PARAMETERS_LOCKED: "The parameters can no longer be changed.",
    ELECTION_SCHEDULE_LOCKED: "The schedule can no longer be changed.",
    ELECTION_TRANSITION_INVALID: "This state change is not allowed.",
    ELECTION_TRUSTEES_LOCKED: "The trustees can no longer be changed.",
    INCOMPATIBLE_MEMBERSHIP: "This person holds a mandate that is incompatible with the function.",
    KKW_BODY_INVALID: "The commission is invalid.",
    MEMBERSHIP_VOIDED: "The membership has been voided.",
    NOMINATIONS_CLOSED: "Nominations are closed.",
    NOT_ENOUGH_TRUSTEES: "There are not enough trustees.",
    NO_ACCEPTED_CANDIDACIES: "There are no accepted candidacies.",
    ORDER_TOO_LATE: "The election has to be ordered at least 31 days before the end of the term.",
    PARAMETERS_MISSING: "The election parameters are not set.",
    PARITY_ALREADY_DECLARED: "The parity group has already been declared.",
    PARITY_DECLARATION_MISSING: "A parity declaration is missing.",
    PARITY_DECLARATION_REQUIRED: "A parity declaration is required.",
    QUESTION_FUNCTION_REQUIRED: "The function of the question is required.",
    REASON_REQUIRED: "A reason is required.",
    RESULT_ALREADY_APPROVED: "The result has already been approved.",
    RESULT_ALREADY_COMPUTED: "The result has already been computed.",
    RESULT_NOT_COMPUTED: "The result has not been computed yet.",
    ROLL_ALREADY_FROZEN: "The roll has already been frozen.",
    ROLL_DATE_IN_FUTURE: "The roll date cannot be in the future.",
    ROLL_DATE_REQUIRED: "The roll date is required.",
    ROLL_NOT_AVAILABLE: "The roll is not available.",
    ROLL_NOT_FROZEN: "The roll has not been frozen yet.",
    SCHEDULE_INCOMPLETE: "The schedule is incomplete.",
    SCHEDULE_ORDER_INVALID: "The dates are in the wrong order.",
    SEATS_EXCEED_VACANCIES: "The seats exceed the vacancies.",
    SEATS_FULL_MISMATCH: "The full number of seats does not match.",
    SEATS_FULL_REQUIRED: "The full number of seats is required.",
    SEATS_INVALID: "The number of seats is invalid.",
    SETUP_DEFECTIVE: "The voting setup is defective.",
    SETUP_AWAITING_PARTICIPANTS: "The trustees and the credential authority have not finished their part in the voting system yet.",
    SETUP_NOT_VERIFIED: "The voting setup has not been verified.",
    TALLY_INVALID: "The tally is invalid.",
    TALLY_NOT_READY: "The tally is not ready.",
    TALLY_UNKNOWN_CANDIDACY: "The tally contains an unknown candidacy.",
    TARGET_BODY_NOT_ELECTED: "This organ is not elected in this election.",
    TARGET_BODY_INVALID: "The target organ is invalid.",
    TARGET_BODY_REQUIRED: "The target organ is required.",
    TARGET_QUESTION_MISSING: "The question was not found.",
    TERM_START_REQUIRED: "The start of the term is required.",
    TIE_ALREADY_RESOLVED: "The tie has already been resolved.",
    TIE_ORDER_INVALID: "The order of the tied candidates is invalid.",
    TOO_CLOSE_TO_TERM_END: "No supplementary election is held in the last 62 days of the term.",
    TRANSITION_NOT_AVAILABLE: "This transition is not available.",
    TRUSTEES_CHAIR_REQUIRED: "The chair of the commission has to be a trustee.",
    TRUSTEES_COUNT_INVALID: "The number of trustees is invalid.",
    TRUSTEES_DUPLICATE: "A trustee is listed twice.",
    TRUSTEES_NOT_SET: "The trustees are not set.",
    TRUSTEE_IS_CANDIDATE: "A candidate cannot be a trustee.",
    TRUSTEE_IS_IT_PROXY: "The IT proxy cannot be a trustee.",
    TRUSTEE_LOGIN_MISSING: "The trustee has no login.",
    TRUSTEE_NOT_COMMISSION_MEMBER: "A trustee has to be a member of the commission.",
    TURNOUT_BELOW_MINIMUM: "The turnout is below the minimum.",
    TURNOUT_INVALID: "The turnout is invalid.",
    UNDECIDED_CANDIDACIES: "Some candidacies are still undecided.",
};

const commonEn = {
    title: "Elections",
    untitled: "Election without a title",
    vote: "Go to voting",
    newElection: "New election",
    empty: "There are no elections yet.",
    columns: {
        title: "Name",
        kind: "Kind",
        state: "State",
        votingOpen: "Voting opens",
        votingClose: "Voting closes",
    },
    kinds: {
        GENERAL_ASSEMBLY: "General Assembly",
        DISTRICT_ASSEMBLY: "District Assembly",
        SUPPLEMENTARY: "Supplementary election",
        BODY: "Organ election",
    },
    states: {
        DRAFT: "Draft",
        NOMINATIONS_OPEN: "Nominations open",
        VERIFICATION: "Verification",
        READY: "Ready",
        VOTING: "Voting",
        VOTING_CLOSED: "Voting closed",
        RESULT_PUBLISHED: "Result published",
        CANCELLED: "Cancelled",
    },
    tabs: {
        label: "Election sections",
        overview: "Overview and parameters",
        roll: "Roll",
        timeline: "Timeline",
        candidacies: "Candidacies",
        trustees: "Trustees and voting",
    },
    fields: {
        decisionReference: "Resolution number",
        reason: "Reason",
    },
    actions: {
        save: "Save",
        cancel: "Cancel",
        confirm: "Confirm",
    },
    notAvailable: "You do not have access to the elections.",
};

export default commonEn;
