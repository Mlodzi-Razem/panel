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

"use client";

import React, { useEffect, useId, useState } from "react";
import { XIcon } from "@phosphor-icons/react/ssr";
import { fetchContacts } from "@/components/mailbox/mailClient";
import { EMAIL_PATTERN, parseRecipients, sameAddress } from "@/components/mailbox/format";
import type { MailContact } from "@/panel-api/mailbox/types";
import styles from "./Mailbox.module.scss";

type Suggestions = { q: string; items: MailContact[] };

export default function RecipientField({label, values, onChange, removeLabel, autoFocus}: {
    label: string;
    values: string[];
    onChange: (next: string[]) => void;
    removeLabel: (address: string) => string;
    autoFocus?: boolean;
}) {
    const id = useId();
    const [draft, setDraft] = useState('');
    const [suggestions, setSuggestions] = useState<Suggestions | null>(null);
    const query = draft.trim();

    useEffect(() => {
        if (query.length < 2) {
            return;
        }
        const controller = new AbortController();
        const timer = setTimeout(() => {
            fetchContacts(query, controller.signal)
                .then(items => setSuggestions({q: query, items}))
                .catch(() => undefined);
        }, 250);
        return () => {
            clearTimeout(timer);
            controller.abort();
        };
    }, [query]);

    const commit = (raw: string) => {
        const added = parseRecipients(raw).filter(address => !values.some(value => sameAddress(value, address)));
        if (added.length > 0) {
            onChange([...values, ...added]);
        }
        setDraft('');
    };

    const visible = suggestions && suggestions.q === query && query.length >= 2
        ? suggestions.items.filter(item => !values.some(value => sameAddress(value, item.email))).slice(0, 8)
        : [];

    return <div className={styles.recipientRow}>
        <label htmlFor={id} className={styles.recipientLabel}>{label}</label>
        <div className={styles.recipientBox}>
            {values.map(address => <span key={address}
                                         className={styles.chip}
                                         data-invalid={!EMAIL_PATTERN.test(address)}>
                {address}
                <button type="button" aria-label={removeLabel(address)}
                        onClick={() => onChange(values.filter(value => value !== address))}>
                    <XIcon aria-hidden/>
                </button>
            </span>)}
            <input id={id}
                   className={styles.recipientInput}
                   value={draft}
                   autoFocus={autoFocus}
                   autoComplete="off"
                   spellCheck={false}
                   onChange={event => {
                       const next = event.target.value;
                       if (/[,;]\s*$/.test(next)) {
                           commit(next);
                       } else {
                           setDraft(next);
                       }
                   }}
                   onKeyDown={event => {
                       if ((event.key === 'Enter' || event.key === 'Tab') && draft.trim()) {
                           event.preventDefault();
                           commit(draft);
                       } else if (event.key === 'Backspace' && !draft && values.length > 0) {
                           onChange(values.slice(0, -1));
                       }
                   }}
                   onBlur={() => {
                       if (draft.trim()) {
                           commit(draft);
                       }
                   }}/>
            {visible.length > 0 && <ul className={styles.suggestions}>
                {visible.map(item => <li key={item.email}>
                    <button type="button"
                            onMouseDown={event => event.preventDefault()}
                            onClick={() => commit(item.email)}>
                        <strong>{item.name ?? item.email}</strong>
                        {item.name && <span>{item.email}</span>}
                    </button>
                </li>)}
            </ul>}
        </div>
    </div>;
}
