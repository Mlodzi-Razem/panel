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

import React, { useEffect, useRef, useState } from "react";
import { useTranslations } from "next-intl";
import { PaperclipIcon, PaperPlaneTiltIcon, TrashIcon, XIcon } from "@phosphor-icons/react/ssr";
import RecipientField from "@/components/mailbox/RecipientField";
import RichEditor from "@/components/mailbox/RichEditor";
import {
    ComposePayload,
    discardDraft,
    fetchSenders,
    MailError,
    saveDraft,
    sendMail,
} from "@/components/mailbox/mailClient";
import { EMAIL_PATTERN, formatSize, htmlToText } from "@/components/mailbox/format";
import { MAX_ATTACHMENT_BYTES, MAX_ATTACHMENT_COUNT } from "@/panel-api/mailbox/limits";
import type { MailSender } from "@/panel-api/mailbox/types";
import { holdReload } from "@/components/pwa/reloadGuard";
import styles from "./Mailbox.module.scss";

export type KeptAttachment = {
    messageId: string;
    attachmentId: string;
    filename: string;
    size: number;
};

export type ComposeInit = {
    mode: 'new' | 'reply' | 'replyAll' | 'forward';
    to: string[];
    cc: string[];
    subject: string;
    bodyHtml: string;
    threadId?: string;
    inReplyTo?: string;
    references?: string;
    bcc?: string[];
    draftId?: string;
    from?: string;
    kept?: KeptAttachment[];
};

const AUTOSAVE_MS = 10_000;
const BACKUP_KEY = "panel.mailbox.compose";

export function readComposeBackup(): ComposeInit | null {
    try {
        const raw = window.sessionStorage.getItem(BACKUP_KEY);
        return raw ? JSON.parse(raw) as ComposeInit : null;
    } catch {
        return null;
    }
}

function clearComposeBackup() {
    try {
        window.sessionStorage.removeItem(BACKUP_KEY);
    } catch {
        return;
    }
}

export default function MailComposer({init, onClose, onSent}: {
    init: ComposeInit;
    onClose: () => void;
    onSent: () => void;
}) {
    const t = useTranslations('mailbox.compose');
    const [to, setTo] = useState(init.to);
    const [cc, setCc] = useState(init.cc);
    const [bcc, setBcc] = useState<string[]>(init.bcc ?? []);
    const [showCc, setShowCc] = useState(init.cc.length > 0);
    const [showBcc, setShowBcc] = useState((init.bcc ?? []).length > 0);
    const [subject, setSubject] = useState(init.subject);
    const [files, setFiles] = useState<File[]>([]);
    const [kept, setKept] = useState<KeptAttachment[]>(init.kept ?? []);
    const [senders, setSenders] = useState<MailSender[]>([]);
    const [from, setFrom] = useState(init.from ?? '');
    const [error, setError] = useState<string | null>(null);
    const [sending, setSending] = useState(false);
    const [saved, setSaved] = useState(false);
    const editor = useRef<HTMLDivElement | null>(null);
    const fileInput = useRef<HTMLInputElement | null>(null);
    const draftId = useRef<string | null>(init.draftId ?? null);
    const dirty = useRef(false);
    const busy = useRef(false);
    const finished = useRef(false);
    const latest = useRef({to, cc, bcc, subject, kept, from});

    useEffect(() => {
        latest.current = {to, cc, bcc, subject, kept, from};
    });

    useEffect(() => {
        const controller = new AbortController();
        fetchSenders(controller.signal)
            .then(list => {
                setSenders(list);
                setFrom(current => (list.some(sender => sender.email.toLowerCase() === current.toLowerCase()
                    && !sender.primary) ? current : ''));
            })
            .catch(() => undefined);
        return () => controller.abort();
    }, []);

    const payload = (): ComposePayload => {
        const html = editor.current?.innerHTML ?? '';
        const state = latest.current;
        return {
            to: state.to,
            cc: state.cc,
            bcc: state.bcc,
            subject: state.subject,
            html,
            text: editor.current?.innerText ?? htmlToText(html),
            ...(init.threadId ? {threadId: init.threadId} : {}),
            ...(init.inReplyTo ? {inReplyTo: init.inReplyTo} : {}),
            ...(init.references ? {references: init.references} : {}),
            ...(draftId.current ? {draftId: draftId.current} : {}),
            ...(state.from ? {from: state.from} : {}),
            ...(state.kept.length > 0
                ? {keep: state.kept.map(({messageId, attachmentId}) => ({messageId, attachmentId}))}
                : {}),
        };
    };

    const hasContent = () => {
        const state = latest.current;
        return state.to.length + state.cc.length + state.bcc.length > 0
            || state.subject.trim().length > 0
            || (editor.current?.innerText.trim().length ?? 0) > 0;
    };

    const autosave = async () => {
        if (!dirty.current || busy.current || finished.current || !hasContent()) {
            return;
        }
        busy.current = true;
        dirty.current = false;
        try {
            const keptAtSave = latest.current.kept;
            const result = await saveDraft(payload(), draftId.current);
            draftId.current = result.id;
            if (keptAtSave.length > 0 && result.messageId && latest.current.kept === keptAtSave) {
                const messageId = result.messageId;
                setKept(result.attachments.map(attachment => ({
                    messageId,
                    attachmentId: attachment.id,
                    filename: attachment.filename,
                    size: attachment.size,
                })));
            }
            setSaved(true);
        } catch {
            dirty.current = true;
        } finally {
            busy.current = false;
        }
    };

    const autosaveRef = useRef(autosave);
    const backupRef = useRef<() => void>(() => undefined);

    const backup = () => {
        if (finished.current) {
            return;
        }
        const state = latest.current;
        const snapshot: ComposeInit = {
            ...init,
            to: state.to,
            cc: state.cc,
            bcc: state.bcc,
            subject: state.subject,
            bodyHtml: editor.current?.innerHTML ?? init.bodyHtml,
            kept: state.kept,
            ...(state.from ? {from: state.from} : {}),
            ...(draftId.current ? {draftId: draftId.current} : {}),
        };
        try {
            window.sessionStorage.setItem(BACKUP_KEY, JSON.stringify(snapshot));
        } catch {
            return;
        }
    };

    useEffect(() => {
        autosaveRef.current = autosave;
        backupRef.current = backup;
    });

    useEffect(() => {
        const release = holdReload();
        const timer = setInterval(() => {
            backupRef.current();
            void autosaveRef.current();
        }, AUTOSAVE_MS);
        const onHidden = () => {
            if (document.visibilityState === "hidden") {
                backupRef.current();
                void autosaveRef.current();
            }
        };
        const onLeave = () => backupRef.current();
        document.addEventListener("visibilitychange", onHidden);
        window.addEventListener("pagehide", onLeave);
        return () => {
            release();
            clearInterval(timer);
            document.removeEventListener("visibilitychange", onHidden);
            window.removeEventListener("pagehide", onLeave);
        };
    }, []);

    const touch = () => {
        dirty.current = true;
        setSaved(false);
    };

    const addFiles = (picked: FileList | null) => {
        if (!picked) {
            return;
        }
        const next = [...files, ...Array.from(picked)];
        const total = next.reduce((sum, file) => sum + file.size, 0) + kept.reduce((sum, item) => sum + item.size, 0);
        if (total > MAX_ATTACHMENT_BYTES || next.length + kept.length > MAX_ATTACHMENT_COUNT) {
            setError(t('errTooLarge'));
            return;
        }
        setError(null);
        setFiles(next);
    };

    const send = async () => {
        if (sending) {
            return;
        }
        const state = latest.current;
        const all = [...state.to, ...state.cc, ...state.bcc];
        if (all.length === 0) {
            setError(t('errNoRecipients'));
            return;
        }
        const invalid = all.find(address => !EMAIL_PATTERN.test(address));
        if (invalid) {
            setError(t('errInvalidRecipient', {address: invalid}));
            return;
        }
        setError(null);
        setSending(true);
        finished.current = true;
        while (busy.current) {
            await new Promise(resolve => setTimeout(resolve, 100));
        }
        try {
            await sendMail(payload(), files);
            clearComposeBackup();
            onSent();
        } catch (failure) {
            finished.current = false;
            setSending(false);
            setError(failure instanceof MailError && failure.code === 'ATTACHMENTS_TOO_LARGE'
                ? t('errTooLarge') : t('errSend'));
        }
    };

    const discard = async () => {
        finished.current = true;
        clearComposeBackup();
        const id = draftId.current;
        onClose();
        if (id) {
            try {
                await discardDraft(id);
            } catch {
                return;
            }
        }
    };

    const saveAndClose = async () => {
        await autosave();
        finished.current = true;
        clearComposeBackup();
        onClose();
    };

    const title = t(`title.${init.mode}`);

    return <section className={styles.composer} role="dialog" aria-modal="false" aria-label={title}>
        <header className={styles.composerHead}>
            <h2>{title}</h2>
            {saved && <span className={styles.saved} role="status">{t('draftSaved')}</span>}
            <button type="button" className={styles.iconButton} aria-label={t('close')} onClick={() => void saveAndClose()}>
                <XIcon aria-hidden/>
            </button>
        </header>
        <div className={styles.composerBody}>
            {senders.length > 1 && <label className={styles.senderRow}>
                <span>{t('from')}</span>
                <select value={from} onChange={event => {
                    setFrom(event.target.value);
                    touch();
                }}>
                    {senders.map(sender => <option key={sender.email}
                                                   value={sender.primary ? '' : sender.email}>
                        {sender.name ? `${sender.name} <${sender.email}>` : sender.email}
                    </option>)}
                </select>
            </label>}
            <RecipientField label={t('to')} values={to} autoFocus={init.mode === 'new' || init.mode === 'forward'}
                            onChange={next => {
                                setTo(next);
                                touch();
                            }} removeLabel={address => t('recipientRemove', {address})}/>
            {(!showCc || !showBcc) && <div className={styles.ccToggles}>
                {!showCc && <button type="button" onClick={() => setShowCc(true)}>{t('showCc')}</button>}
                {!showBcc && <button type="button" onClick={() => setShowBcc(true)}>{t('showBcc')}</button>}
            </div>}
            {showCc && <RecipientField label={t('cc')} values={cc}
                                       onChange={next => {
                                           setCc(next);
                                           touch();
                                       }} removeLabel={address => t('recipientRemove', {address})}/>}
            {showBcc && <RecipientField label={t('bcc')} values={bcc}
                                        onChange={next => {
                                            setBcc(next);
                                            touch();
                                        }} removeLabel={address => t('recipientRemove', {address})}/>}
            <input className={styles.subjectInput}
                   value={subject}
                   maxLength={998}
                   aria-label={t('subject')}
                   placeholder={t('subject')}
                   onChange={event => {
                       setSubject(event.target.value);
                       touch();
                   }}/>
            <RichEditor editorRef={editor}
                        initialHtml={init.bodyHtml}
                        onInput={touch}
                        labels={{
                            editor: t('body'),
                            bold: t('bold'),
                            italic: t('italic'),
                            underline: t('underline'),
                            list: t('bulletList'),
                            link: t('link'),
                            linkPrompt: t('linkPrompt'),
                        }}/>
            {files.length + kept.length > 0 && <ul className={styles.fileList}>
                {kept.map((item, index) => <li key={`${item.messageId}-${item.attachmentId}`}>
                    <PaperclipIcon aria-hidden/>
                    <span>{item.filename}</span>
                    <small>{formatSize(item.size)}</small>
                    <button type="button" aria-label={t('removeAttachment', {name: item.filename})}
                            onClick={() => {
                                setKept(kept.filter((_, i) => i !== index));
                                touch();
                            }}>
                        <XIcon aria-hidden/>
                    </button>
                </li>)}
                {files.map((file, index) => <li key={`${file.name}-${index}`}>
                    <PaperclipIcon aria-hidden/>
                    <span>{file.name}</span>
                    <small>{formatSize(file.size)}</small>
                    <button type="button" aria-label={t('removeAttachment', {name: file.name})}
                            onClick={() => setFiles(files.filter((_, i) => i !== index))}>
                        <XIcon aria-hidden/>
                    </button>
                </li>)}
            </ul>}
        </div>
        {error && <p className={styles.composerError} role="alert">{error}</p>}
        <footer className={styles.composerFoot}>
            <button type="button" className={styles.primaryButton} disabled={sending} onClick={() => void send()}>
                <PaperPlaneTiltIcon aria-hidden/> {sending ? t('sending') : t('send')}
            </button>
            <input ref={fileInput} type="file" multiple hidden onChange={event => {
                addFiles(event.target.files);
                event.target.value = '';
            }}/>
            <button type="button" className={styles.ghostButton} aria-label={t('attach')} title={t('attach')}
                    onClick={() => fileInput.current?.click()}>
                <PaperclipIcon aria-hidden/>
            </button>
            <button type="button" className={styles.ghostButton} disabled={sending} onClick={() => void discard()}>
                <TrashIcon aria-hidden/> {t('discard')}
            </button>
        </footer>
    </section>;
}
