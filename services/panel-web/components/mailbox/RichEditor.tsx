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

import React from "react";
import { LinkSimpleIcon, ListBulletsIcon, TextBIcon, TextItalicIcon, TextUnderlineIcon } from "@phosphor-icons/react/ssr";
import styles from "./Mailbox.module.scss";

export type RichEditorLabels = {
    editor: string;
    bold: string;
    italic: string;
    underline: string;
    list: string;
    link: string;
    linkPrompt: string;
};

function run(command: string, value?: string) {
    document.execCommand(command, false, value);
}

function safeUrl(raw: string | null): string | null {
    const value = raw?.trim();
    if (!value) {
        return null;
    }
    if (/^(https?:\/\/|mailto:)/i.test(value)) {
        return value;
    }
    if (/^[^\s:@]+@[^\s:@]+$/.test(value)) {
        return `mailto:${value}`;
    }
    if (/^[\w.-]+\.[a-z]{2,}(\/\S*)?$/i.test(value)) {
        return `https://${value}`;
    }
    return null;
}

export default function RichEditor({editorRef, initialHtml, labels, onInput}: {
    editorRef: React.RefObject<HTMLDivElement | null>;
    initialHtml: string;
    labels: RichEditorLabels;
    onInput: () => void;
}) {
    const keep = (event: React.MouseEvent) => event.preventDefault();

    const insertLink = () => {
        const url = safeUrl(window.prompt(labels.linkPrompt, 'https://'));
        if (url) {
            run('createLink', url);
            onInput();
        }
    };

    const button = (label: string, icon: React.ReactNode, action: () => void) =>
        <button type="button" className={styles.toolButton} aria-label={label} title={label}
                onMouseDown={keep} onClick={() => {
            action();
            onInput();
        }}>
            {icon}
        </button>;

    return <div className={styles.editorWrap}>
        <div className={styles.toolbar} role="toolbar" aria-label={labels.editor}>
            {button(labels.bold, <TextBIcon aria-hidden/>, () => run('bold'))}
            {button(labels.italic, <TextItalicIcon aria-hidden/>, () => run('italic'))}
            {button(labels.underline, <TextUnderlineIcon aria-hidden/>, () => run('underline'))}
            {button(labels.list, <ListBulletsIcon aria-hidden/>, () => run('insertUnorderedList'))}
            <button type="button" className={styles.toolButton} aria-label={labels.link} title={labels.link}
                    onMouseDown={keep} onClick={insertLink}>
                <LinkSimpleIcon aria-hidden/>
            </button>
        </div>
        <div ref={editorRef}
             className={styles.editor}
             contentEditable
             role="textbox"
             aria-multiline="true"
             aria-label={labels.editor}
             spellCheck
             suppressContentEditableWarning
             onInput={onInput}
             onPaste={event => {
                 event.preventDefault();
                 run('insertText', event.clipboardData.getData('text/plain'));
                 onInput();
             }}
             dangerouslySetInnerHTML={{__html: initialHtml}}/>
    </div>;
}
