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

const accountsEn = {
    activation: {
        metaTitle: "Activate your account",
        title: "Set your password",
        password: "New password",
        repeat: "Repeat the password",
        submit: "Activate the account",
        submitting: "Activating…",
        errors: {
            tooShort: "The password needs at least 12 characters.",
            mismatch: "The passwords differ.",
            invalid: "Google did not accept this password. Choose another one.",
            unavailable: "This link is no longer active.",
            error: "The account could not be activated. Try again in a moment.",
        },
        unavailable: {
            title: "The link is not active",
            body: "Ask your district board for a new link.",
        },
        done: {
            title: "The account is active",
            signIn: "Sign in",
        },
    },
    member: {
        title: "Workspace account",
        state: {
            PENDING: "Being created",
            CREATED: "Waiting for activation",
            ACTIVATED: "Active",
            FAILED: "Not created",
        },
        expires: "Link valid until {date}",
        resend: "Send a new link",
        resent: "A new link was sent",
    },
};

export default accountsEn;
