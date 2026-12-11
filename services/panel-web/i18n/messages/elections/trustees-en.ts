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

const trusteesEn = {
    trustees: {
        title: "Trustees",
        columns: {name: "Member", role: "Role"},
        roles: {TRUSTEE: "Trustee", CREDENTIAL_AUTHORITY: "Credential authority"},
        threshold: "Decryption threshold",
        empty: "No trustees appointed",
        selectLegend: "Members of the commission",
        chair: "Chair",
        save: "Save trustees",
        saved: "Trustees saved",
        appoint: "Appoint automatically",
        appointConfirm: "Replace the trustees with the automatic appointment?",
        bodyError: "The commission could not be loaded",
    },
    belenios: {
        title: "Voting system",
        ballotMode: "Ballot",
        ballotModes: {PLURALITY: "Standard", ACCEPTANCE: "Acceptance"},
        steps: {
            BELENIOS_DRAFT_CREATED: "Election created",
            BELENIOS_QUESTIONS_SET: "Questions set",
            BELENIOS_VOTERS_SET: "Voters set",
            BELENIOS_CREDENTIALS_GENERATED: "Voter credentials generated",
            BELENIOS_TRUSTEES_SET: "Trustees set",
            BELENIOS_DATES_SET: "Dates set",
            CREDENTIALS_SECRECY_VERIFIED: "Voter credential secrecy verified",
            BELENIOS_VALIDATED: "Setup validated",
        },
        stepDone: "Done",
        stepPending: "Pending",
        setup: "Set up the election",
        sync: "Synchronize",
        tally: "Count the votes",
        tallyConfirm: "Counting is irreversible. Count the votes?",
        fetchResult: "Fetch the result",
        progress: {trustees: "Trustee keys", credentials: "Voter credentials"},
    },
    tasks: {
        title: "Your tasks in the voting system",
        kinds: {TRUSTEE_KEYS: "Trustee key", TRUSTEE_DECRYPTION: "Result decryption"},
        open: "Open",
    },
    turnout: {
        title: "Turnout",
        voted: "Voted",
        rollSize: "Eligible",
        percent: "Turnout",
    },
    result: {
        title: "Result",
        none: "No result yet",
        status: {TIE_PENDING: "Tie to resolve", COMPUTED: "Computed", APPROVED: "Approved"},
        outcome: {ELECTED: "Elected", SKIPPED_PARITY: "Skipped (parity)", NOT_ELECTED: "Not elected", REJECTED_BY_VOTERS: "Rejected by voters"},
        groups: {FEMALE: "Women", NON_FEMALE: "Others"},
        columns: {name: "Candidate", votes: "Votes", votesFor: "For", votesAgainst: "Against", votesAbstain: "Abstain", group: "Group", outcome: "Outcome"},
        ballotMode: "Ballot",
        ballotModes: {PLURALITY: "Standard", ACCEPTANCE: "Acceptance"},
        seats: "Seats to fill",
        unfilled: "Unfilled seats",
        protocol: "Protocol PDF",
        blankVotes: "Blank votes",
        voted: "Votes cast",
        rollSize: "Eligible",
        quorum: "Turnout requirement",
        quorumMet: "Met",
        quorumNotMet: "Not met",
        approvedAt: "Approved",
        approvalReference: "Approval resolution",
        termStart: "Term start",
    },
    tie: {
        title: "Resolve the tie",
        rank: "Place",
        submit: "Resolve tie",
        confirm: "The ranking is final. Resolve the tie?",
    },
    approval: {
        title: "Approve the protocol",
        open: "Approve protocol",
        termStart: "Term start",
        warnings: {
            legend: "Confirmed warnings",
            TERM_LIMIT_EXCEEDED: "Term limit exceeded",
            SINGLE_PERSON_EXEMPTION_LOST: "Single-person exemption lost",
            FULL_LEGAL_CAPACITY_REQUIRED: "Full legal capacity required",
            DISTRICT_BOARD_SIZE_EXCEEDS_STATUTE: "District board larger than the statute allows",
        },
        confirm: "Approving the protocol grants the mandates and cannot be undone. Approve?",
        submit: "Approve",
    },
};

export default trusteesEn;
