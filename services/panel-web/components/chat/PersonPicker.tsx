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
import { fetchPeople } from "@/components/chat/chatClient";
import type { MailContact } from "@/panel-api/mailbox/types";
import styles from "./Chat.module.scss";

type Found = { q: string; items: MailContact[] };

export default function PersonPicker({value, onChange, onPick, label, listLabel}: {
    value: string;
    onChange: (next: string) => void;
    onPick: (email: string, name: string | null) => void;
    label: string;
    listLabel: string;
}) {
    const id = useId();
    const [found, setFound] = useState<Found | null>(null);
    const [active, setActive] = useState(-1);
    const [dismissed, setDismissed] = useState(false);
    const query = value.trim();

    useEffect(() => {
        if (query.length < 2) {
            return;
        }
        const controller = new AbortController();
        const timer = setTimeout(() => {
            fetchPeople(query, controller.signal)
                .then(items => setFound({q: query, items}))
                .catch(() => undefined);
        }, 200);
        return () => {
            clearTimeout(timer);
            controller.abort();
        };
    }, [query]);

    const items = !dismissed && found && found.q === query && query.length >= 2 ? found.items : [];
    const open = items.length > 0;
    const optionId = (index: number) => `${id}-option-${index}`;

    return <div className={styles.personPicker}>
        <input type="text"
               value={value}
               autoFocus
               maxLength={320}
               autoComplete="off"
               spellCheck={false}
               role="combobox"
               aria-expanded={open}
               aria-controls={`${id}-list`}
               aria-autocomplete="list"
               aria-activedescendant={open && active >= 0 ? optionId(active) : undefined}
               placeholder={label}
               aria-label={label}
               onChange={event => {
                   onChange(event.target.value);
                   setActive(-1);
                   setDismissed(false);
               }}
               onKeyDown={event => {
                   if (event.key === 'ArrowDown' && open) {
                       event.preventDefault();
                       setActive(current => (current + 1) % items.length);
                   } else if (event.key === 'ArrowUp' && open) {
                       event.preventDefault();
                       setActive(current => current <= 0 ? items.length - 1 : current - 1);
                   } else if (event.key === 'Enter' && open && active >= 0) {
                       event.preventDefault();
                       const item = items[active];
                       onPick(item.email, item.name);
                   } else if (event.key === 'Escape' && open) {
                       event.preventDefault();
                       event.stopPropagation();
                       setDismissed(true);
                       setActive(-1);
                   }
               }}/>
        {open && <ul id={`${id}-list`} role="listbox" aria-label={listLabel} className={styles.personList}>
            {items.map((item, index) => <li key={item.email}
                                            id={optionId(index)}
                                            role="option"
                                            aria-selected={index === active}
                                            data-active={index === active}
                                            onMouseDown={event => event.preventDefault()}
                                            onMouseEnter={() => setActive(index)}
                                            onClick={() => onPick(item.email, item.name)}>
                <strong>{item.name ?? item.email}</strong>
                {item.name && <span>{item.email}</span>}
            </li>)}
        </ul>}
    </div>;
}
