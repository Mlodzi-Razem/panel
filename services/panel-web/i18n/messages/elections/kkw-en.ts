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

const kkwEn = {
    sections: {
        details: "Election",
        schedule: "Schedule",
        parameters: "Parameters",
        ballot: "Ballot",
        transition: "Change of state",
        parity: "Parity",
        roll: "Roll",
        derived: "Deadlines",
        events: "History",
    },
    facts: {
        title: "Name",
        kind: "Kind",
        state: "State",
        kkw: "Commission",
        district: "District",
        decisionReference: "Resolution number",
        createdAt: "Created",
        notSet: "Not set",
    },
    schedule: {
        nominationsOpenAt: "Nominations open",
        nominationsCloseAt: "Nominations close",
        verificationDeadlineAt: "Verification deadline",
        votingOpenAt: "Voting opens",
        votingCloseAt: "Voting closes",
        resultsAnnouncementAt: "Results announced",
    },
    parameters: {
        targetBody: "Organ",
        seatsToFill: "Seats to fill",
        seatsFull: "Full number of seats",
        rollDate: "Roll date",
        blankVote: "Blank vote",
        ballotMode: "Ballot",
        ballotModes: {PLURALITY: "Standard", ACCEPTANCE: "Acceptance"},
        tieRule: "Tie rule",
        minTurnoutPercent: "Minimum turnout (%)",
        yes: "Yes",
        no: "No",
        tieRules: {
            KKW_DECISION: "Decision of the commission",
        },
        empty: "Choose an organ",
    },
    ballot: {
        body: "Organ",
        seats: "Seats",
        maxChoices: "Maximum choices",
    },
    transition: {
        target: "New state",
        empty: "Choose a state",
        none: "No state change is available.",
    },
    parity: {
        seatsFull: "Full number of seats",
        cap: "Limit per group",
        remainingFemale: "Remaining seats, female group",
        remainingNonFemale: "Remaining seats, other group",
        withoutDeclaration: "Members without a declaration",
        unreachable: "Parity cannot be reached",
        ok: "Parity can be reached",
        notAvailable: "Set the parameters first.",
    },
    roll: {
        policy: "Policy",
        entries: "Voters",
        frozenAt: "Frozen",
        freeze: "Freeze the roll",
        none: "The roll has not been frozen yet.",
        preview: {
            title: "Roll preview",
            asOf: "Day assessed",
            today: "Counted on today",
            eligible: "Eligible",
            excluded: "Excluded",
            missingAddress: "No domain address",
            number: "Number",
            name: "Name",
            reasons: "Reasons",
            reason: {
                NOT_ORDINARY: "Not an ordinary member",
                NOT_ACTIVE: "Not an active member",
                SUSPENDED: "Suspended",
                ARREARS: "Overdue fees (4 months or more)",
                NO_DISTRICT: "Not in this district",
                TEST_ALLOWLIST: "Outside the test allowlist",
            },
        },
    },
    derived: {
        silenceFrom: "Campaign silence from",
        silenceUntil: "Campaign silence until",
        resultDeadline: "Result deadline",
        appealsUntil: "Appeals until",
        rulingUntil: "Ruling until",
    },
    events: {
        empty: "There are no events yet.",
        fields: "Fields",
    },
    create: {
        title: "New election",
        kind: "Kind",
        kkwBody: "Commission",
        districtBody: "District",
        districtEmpty: "No district",
        kkwEmpty: "Choose a commission",
        submit: "Create election",
    },
    eventTypes: {
        DRAFT_CREATED: "Draft created",
        DRAFT_UPDATED: "Draft updated",
        SCHEDULE_SET: "Schedule set",
        QUESTIONS_SET: "Questions set",
        TRUSTEES_SET: "Trustees set",
        NOMINATIONS_OPENED: "Nominations opened",
        CANDIDACY_SUBMITTED: "Candidacy submitted",
        CANDIDACY_CONSENTED: "Candidate consented",
        CANDIDACY_VERIFIED: "Candidacy verified",
        VERIFICATION_STARTED: "Verification started",
        MARKED_READY: "Marked ready",
        CANCELLED: "Election cancelled",
        ROLL_FROZEN: "Roll frozen",
        CREDENTIALS_PUBLIC_RECEIVED: "Public credentials received",
        SETUP_VERIFIED: "Voting setup verified",
        OPENED: "Voting opened",
        CLOSED: "Voting closed",
        TALLY_REQUESTED: "Tally requested",
        RESULT_PUBLISHED: "Result published",
        PROTOCOL_APPROVED: "Protocol approved",
        MANDATES_GRANTED: "Mandates granted",
        PARAMETERS_SET: "Parameters set",
        PARAMETERS_CORRECTED: "Parameters corrected",
        PARITY_DECLARED: "Parity declared",
        PARITY_UNREACHABLE: "Parity unreachable",
        TRUSTEES_APPOINTED: "Trustees appointed",
        TRUSTEE_EXCLUDED: "Trustee excluded",
        SCHEDULE_WARNING: "Schedule warning",
        RESULT_COMPUTED: "Result computed",
        TIE_PENDING: "Tie pending",
        TIE_RESOLVED: "Tie resolved",
        SEATS_UNFILLED: "Seats left unfilled",
        MANDATE_ENDED: "Mandate ended",
        BELENIOS_DRAFT_CREATED: "Voting draft created",
        BALLOT_MODE_SET: "Ballot type set",
        BELENIOS_QUESTIONS_SET: "Voting questions set",
        BELENIOS_VOTERS_SET: "Voting roll sent",
        BELENIOS_CREDENTIALS_GENERATED: "Voting credentials generated",
        BELENIOS_TRUSTEES_SET: "Voting trustees set",
        BELENIOS_DATES_SET: "Voting dates set",
        BELENIOS_VALIDATED: "Voting setup validated",
        SETUP_FAILED: "Voting setup failed",
        CREDENTIALS_SECRECY_VERIFIED: "Verified that nobody downloaded the private credentials",
        TALLY_RELEASED: "Tally released",
    },
};

export default kkwEn;
