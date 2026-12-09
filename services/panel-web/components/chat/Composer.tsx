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

import React, { useRef } from "react";
import { PaperclipIcon, PaperPlaneRightIcon, XIcon } from "@phosphor-icons/react/ssr";
import styles from "./Chat.module.scss";

export default function Composer({value, onChange, onSubmit, sending, placeholder, sendLabel, files, onFiles, attachLabel, removeLabel, replyLabel, cancelReplyLabel, onCancelReply}: {
    value: string;
    onChange: (value: string) => void;
    onSubmit: () => void;
    sending: boolean;
    placeholder: string;
    sendLabel: string;
    files: File[];
    onFiles: (files: File[]) => void;
    attachLabel: string;
    removeLabel: string;
    replyLabel?: string | null;
    cancelReplyLabel?: string;
    onCancelReply?: () => void;
}) {
    const picker = useRef<HTMLInputElement | null>(null);

    return <form className={styles.composer} onSubmit={event => {
        event.preventDefault();
        onSubmit();
    }}>
        {replyLabel && <span className={styles.replyChip}>
            {replyLabel}
            <button type="button" aria-label={cancelReplyLabel} onClick={onCancelReply}>
                <XIcon aria-hidden/>
            </button>
        </span>}
        {files.length > 0 && <ul className={styles.fileChips}>
            {files.map((file, index) => <li key={`${file.name}-${index}`} className={styles.replyChip}>
                <PaperclipIcon aria-hidden/>
                <span className={styles.fileName}>{file.name}</span>
                <button type="button" aria-label={`${removeLabel}: ${file.name}`} disabled={sending}
                        onClick={() => onFiles(files.filter((_, at) => at !== index))}>
                    <XIcon aria-hidden/>
                </button>
            </li>)}
        </ul>}
        <div className={styles.composerRow}>
            <input ref={picker} type="file" multiple hidden onChange={event => {
                const picked = Array.from(event.target.files ?? []);
                event.target.value = '';
                if (picked.length > 0) {
                    onFiles([...files, ...picked]);
                }
            }}/>
            <button type="button" className={styles.attach} disabled={sending} aria-label={attachLabel}
                    onClick={() => picker.current?.click()}>
                <PaperclipIcon aria-hidden/>
            </button>
            <textarea value={value} rows={1} maxLength={32000} placeholder={placeholder}
                      aria-label={placeholder}
                      onChange={event => onChange(event.target.value)}
                      onKeyDown={event => {
                          if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
                              event.preventDefault();
                              onSubmit();
                          }
                      }}/>
            <button type="submit" className={styles.send} disabled={sending || (!value.trim() && files.length === 0)}
                    aria-label={sendLabel}>
                <PaperPlaneRightIcon aria-hidden weight="fill"/>
            </button>
        </div>
    </form>;
}
