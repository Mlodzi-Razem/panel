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

import React from "react";
import { PaperclipIcon } from "@phosphor-icons/react/ssr";
import { toRef } from "@/panel-api/chat/refs";
import type { CommunityAttachment } from "@/panel-api/community/community";
import styles from "./Kawiarnia.module.scss";

export default function Attachments({items, label}: { items: CommunityAttachment[]; label: string }) {
    if (items.length === 0) {
        return null;
    }
    return <ul className={styles.attachments}>
        {items.map(item => {
            const url = `/api/czat/attachments/${toRef(item.name)}`;
            return <li key={item.name}>
                {item.contentType.startsWith('image/')
                    ? <a href={url} target="_blank" rel="noopener noreferrer">
                        {/* eslint-disable-next-line @next/next/no-img-element */}
                        <img src={url} alt={item.contentName || label} loading="lazy" decoding="async"/>
                    </a>
                    : <a href={url} download>
                        <PaperclipIcon aria-hidden/> {item.contentName || label}
                    </a>}
            </li>;
        })}
    </ul>;
}
