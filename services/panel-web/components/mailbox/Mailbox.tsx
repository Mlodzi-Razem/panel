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

import React, { useCallback, useEffect, useEffectEvent, useRef, useState } from "react";
import { useLocale, useTranslations } from "next-intl";
import {
    ArrowClockwiseIcon,
    EnvelopeSimpleOpenIcon,
    MagnifyingGlassIcon,
    PlugsConnectedIcon,
    XIcon,
} from "@phosphor-icons/react/ssr";
import { requestGoogleConsent } from "@/auth/googleGrant";
import FolderList from "@/components/mailbox/FolderList";
import MailComposer, { ComposeInit, readComposeBackup } from "@/components/mailbox/MailComposer";
import ReadingPane, { ThreadAction } from "@/components/mailbox/ReadingPane";
import ThreadList from "@/components/mailbox/ThreadList";
import { buildCompose, ComposeMode } from "@/components/mailbox/compose";
import { ALL_MAIL, SHARED_PREFIX, sharedQuery, sortedLabels, textToHtml } from "@/components/mailbox/format";
import {
    fetchDraftOfMessage,
    fetchLabels,
    fetchShared,
    fetchThread,
    fetchThreads,
    MailError,
    modifyThread,
    trashThread,
} from "@/components/mailbox/mailClient";
import { MAILBOX_CHANGED_EVENT } from "@/components/mailbox/useMailUnread";
import { EmptyState } from "@/components/ui/Blocks";
import type { MailLabel, MailThread, SharedMailbox, ThreadSummary } from "@/panel-api/mailbox/types";
import styles from "./Mailbox.module.scss";

type Problem = 'grant' | 'throttled' | 'error' | null;
type ListState = { key: string; threads: ThreadSummary[]; next: string | null; loadingMore: boolean; failed: boolean };
type ThreadState = { id: string; thread: MailThread | null; failed: boolean };
type View = 'folders' | 'list' | 'reading';
type Compose = { key: number; init: ComposeInit };

function problemOf(error: unknown): Problem {
    if (error instanceof MailError) {
        if (error.code === 'GOOGLE_GRANT_REQUIRED' || error.status === 409) {
            return 'grant';
        }
        if (error.code === 'MAILBOX_THROTTLED' || error.status === 503) {
            return 'throttled';
        }
    }
    return 'error';
}

function listParams(label: string, query: string): { label: string; q: string } {
    if (!label.startsWith(SHARED_PREFIX)) {
        return {label, q: query};
    }
    const base = sharedQuery(label.slice(SHARED_PREFIX.length));
    return {label: ALL_MAIL, q: query ? `${base} ${query}` : base};
}

function isAbort(error: unknown): boolean {
    return error instanceof DOMException && error.name === 'AbortError';
}

export default function Mailbox({selfEmail}: { selfEmail: string }) {
    const t = useTranslations('mailbox');
    const locale = useLocale();
    const [labels, setLabels] = useState<MailLabel[] | null>(null);
    const [shared, setShared] = useState<SharedMailbox[]>([]);
    const [problem, setProblem] = useState<Problem>(null);
    const [label, setLabel] = useState('INBOX');
    const [queryInput, setQueryInput] = useState('');
    const [query, setQuery] = useState('');
    const [list, setList] = useState<ListState | null>(null);
    const [selectedId, setSelectedId] = useState<string | null>(null);
    const [detail, setDetail] = useState<ThreadState | null>(null);
    const [imagesFor, setImagesFor] = useState<string | null>(null);
    const [view, setView] = useState<View>('list');
    const [compose, setCompose] = useState<Compose | null>(null);
    const [notice, setNotice] = useState<string | null>(null);
    const [labelsTick, setLabelsTick] = useState(0);
    const [reloadTick, setReloadTick] = useState(0);
    const noticeTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
    const composeCounter = useRef(0);

    const listKey = `${label}\n${query}`;
    const listLoading = list?.key !== listKey;
    const imagesShown = imagesFor !== null && imagesFor === selectedId;
    const thread = detail && detail.id === selectedId ? detail.thread : null;
    const threadFailed = detail !== null && detail.id === selectedId && detail.failed;

    const flash = useCallback((message: string) => {
        setNotice(message);
        if (noticeTimer.current) {
            clearTimeout(noticeTimer.current);
        }
        noticeTimer.current = setTimeout(() => setNotice(null), 5000);
    }, []);

    useEffect(() => () => {
        if (noticeTimer.current) {
            clearTimeout(noticeTimer.current);
        }
    }, []);

    useEffect(() => {
        const refresh = () => {
            setLabelsTick(value => value + 1);
            setReloadTick(value => value + 1);
        };
        window.addEventListener(MAILBOX_CHANGED_EVENT, refresh);
        return () => window.removeEventListener(MAILBOX_CHANGED_EVENT, refresh);
    }, []);

    useEffect(() => {
        const controller = new AbortController();
        fetchLabels(controller.signal)
            .then(next => {
                setLabels(next);
                setProblem(current => (current === 'grant' ? null : current));
            })
            .catch(error => {
                if (!isAbort(error)) {
                    setProblem(problemOf(error));
                }
            });
        return () => controller.abort();
    }, [labelsTick]);

    useEffect(() => {
        const controller = new AbortController();
        fetchShared(controller.signal)
            .then(setShared)
            .catch(() => undefined);
        return () => controller.abort();
    }, [labelsTick]);

    useEffect(() => {
        const controller = new AbortController();
        fetchThreads(listParams(label, query), controller.signal)
            .then(page => setList({
                key: listKey, threads: page.threads, next: page.nextPageToken ?? null, loadingMore: false, failed: false,
            }))
            .catch(error => {
                if (isAbort(error)) {
                    return;
                }
                setProblem(problemOf(error));
                setList({key: listKey, threads: [], next: null, loadingMore: false, failed: true});
            });
        return () => controller.abort();
    }, [label, query, listKey, reloadTick]);

    const afterThreadLoaded = useEffectEvent((loaded: MailThread) => {
        if (!loaded.messages.some(message => message.unread) && !loaded.labelIds.includes('UNREAD')) {
            return;
        }
        setList(current => current && ({
            ...current,
            threads: current.threads.map(item => (item.id === loaded.id ? {...item, unread: false} : item)),
        }));
        modifyThread(loaded.id, [], ['UNREAD'])
            .then(() => setLabelsTick(value => value + 1))
            .catch(() => undefined);
    });

    useEffect(() => {
        if (!selectedId) {
            return;
        }
        const controller = new AbortController();
        fetchThread(selectedId, imagesShown, controller.signal)
            .then(loaded => {
                setDetail({id: selectedId, thread: loaded, failed: false});
                afterThreadLoaded(loaded);
            })
            .catch(error => {
                if (!isAbort(error)) {
                    setDetail({id: selectedId, thread: null, failed: true});
                }
            });
        return () => controller.abort();
    }, [selectedId, imagesShown]);

    const loadMore = useCallback(() => {
        const current = list;
        if (!current || current.key !== listKey || !current.next || current.loadingMore) {
            return;
        }
        const token = current.next;
        setList({...current, loadingMore: true});
        fetchThreads({...listParams(label, query), pageToken: token})
            .then(page => setList(latest => {
                if (!latest || latest.key !== listKey) {
                    return latest;
                }
                const known = new Set(latest.threads.map(item => item.id));
                return {
                    ...latest,
                    threads: [...latest.threads, ...page.threads.filter(item => !known.has(item.id))],
                    next: page.nextPageToken ?? null,
                    loadingMore: false,
                };
            }))
            .catch(() => setList(latest => latest && ({...latest, loadingMore: false, next: null})));
    }, [list, listKey, label, query]);

    const selectFolder = (id: string) => {
        setLabel(id);
        setQuery('');
        setQueryInput('');
        setSelectedId(null);
        setView('list');
    };

    const selectThread = (id: string) => {
        setSelectedId(id);
        setView('reading');
    };

    const submitSearch = (event: React.FormEvent) => {
        event.preventDefault();
        setQuery(queryInput.trim());
        setSelectedId(null);
    };

    const clearSearch = () => {
        setQueryInput('');
        setQuery('');
    };

    const removeFromList = (id: string) => {
        setList(current => current && ({...current, threads: current.threads.filter(item => item.id !== id)}));
        setSelectedId(null);
        setView('list');
        setLabelsTick(value => value + 1);
    };

    const toggleStar = (id: string, starred: boolean) => {
        const apply = (value: boolean) => {
            setList(current => current && ({
                ...current,
                threads: current.threads.map(item => (item.id === id ? {...item, starred: value} : item)),
            }));
            setDetail(current => current && current.thread && current.id === id ? {
                ...current,
                thread: {
                    ...current.thread,
                    labelIds: value
                        ? [...new Set([...current.thread.labelIds, 'STARRED'])]
                        : current.thread.labelIds.filter(x => x !== 'STARRED'),
                },
            } : current);
        };
        apply(!starred);
        (starred ? modifyThread(id, [], ['STARRED']) : modifyThread(id, ['STARRED'], []))
            .catch(() => {
                apply(starred);
                flash(t('errors.action'));
            });
    };

    const act = (action: ThreadAction) => {
        if (!thread) {
            return;
        }
        const id = thread.id;
        const failed = () => flash(t('errors.action'));
        switch (action) {
            case 'star':
                toggleStar(id, thread.labelIds.includes('STARRED'));
                break;
            case 'archive':
                modifyThread(id, [], ['INBOX']).then(() => removeFromList(id)).catch(failed);
                break;
            case 'trash':
                trashThread(id).then(() => removeFromList(id)).catch(failed);
                break;
            case 'restore':
                trashThread(id, true).then(() => removeFromList(id)).catch(failed);
                break;
            case 'markUnread':
                modifyThread(id, ['UNREAD'], []).then(() => {
                    setList(current => current && ({
                        ...current,
                        threads: current.threads.map(item => (item.id === id ? {...item, unread: true} : item)),
                    }));
                    setSelectedId(null);
                    setView('list');
                    setLabelsTick(value => value + 1);
                }).catch(failed);
                break;
        }
    };

    const openCompose = (init: ComposeInit) => {
        composeCounter.current += 1;
        setCompose({key: composeCounter.current, init});
    };

    useEffect(() => {
        const restored = readComposeBackup();
        if (restored) {
            composeCounter.current += 1;
            setCompose({key: composeCounter.current, init: restored});
        }
    }, []);

    const startCompose = (mode: ComposeMode) => {
        if (!thread) {
            return;
        }
        openCompose(buildCompose(mode, thread, selfEmail, locale, {
            reply: (date, sender) => t('compose.quoteHeader', {date, sender}),
            forwardHeader: t('compose.forwardHeader'),
            from: t('compose.forwardFrom'),
            date: t('compose.forwardDate'),
            subject: t('compose.forwardSubject'),
            to: t('compose.forwardTo'),
        }));
    };

    const editDraft = async () => {
        if (!thread) {
            return;
        }
        for (const message of [...thread.messages].reverse()) {
            try {
                const draft = await fetchDraftOfMessage(message.id);
                const messageId = draft.messageId ?? message.id;
                openCompose({
                    mode: 'new',
                    to: message.to.map(address => address.email),
                    cc: message.cc.map(address => address.email),
                    bcc: draft.bcc,
                    subject: thread.subject,
                    bodyHtml: message.html ?? textToHtml(message.text ?? ''),
                    draftId: draft.id,
                    ...(draft.threadId ? {threadId: draft.threadId} : {}),
                    ...(message.headers.inReplyTo ? {inReplyTo: message.headers.inReplyTo} : {}),
                    ...(message.headers.references ? {references: message.headers.references} : {}),
                    kept: draft.attachments.map(attachment => ({
                        messageId,
                        attachmentId: attachment.id,
                        filename: attachment.filename,
                        size: attachment.size,
                    })),
                });
                return;
            } catch (failure) {
                if (!(failure instanceof MailError && failure.status === 404)) {
                    flash(t('errors.generic'));
                    return;
                }
            }
        }
        flash(t('errors.generic'));
    };

    const newMessage = () => openCompose({
        mode: 'new', to: [], cc: [], subject: '', bodyHtml: '',
        ...(label.startsWith(SHARED_PREFIX) ? {from: label.slice(SHARED_PREFIX.length)} : {}),
    });

    if (problem === 'grant') {
        return <div className={styles.blocked}>
            <EmptyState icon={<PlugsConnectedIcon aria-hidden weight="duotone"/>} title={t('grant.title')}>
                <button type="button" className={styles.primaryButton} onClick={() => void requestGoogleConsent()}>
                    {t('grant.connect')}
                </button>
            </EmptyState>
        </div>;
    }

    const groups = sortedLabels(labels ?? []);
    const inTrash = label === 'TRASH';

    return <div className={styles.root} data-view={view}>
        <div className={styles.folderCol}>
            <FolderList system={groups.system} user={groups.user} shared={shared} selected={label}
                        onSelect={selectFolder} onCompose={newMessage}/>
        </div>
        <section className={styles.listCol} aria-label={t('listLabel')}>
            <form className={styles.search} role="search" onSubmit={submitSearch}>
                <MagnifyingGlassIcon aria-hidden/>
                <input value={queryInput} onChange={event => setQueryInput(event.target.value)}
                       placeholder={t('searchPlaceholder')} aria-label={t('search')} maxLength={500}/>
                {queryInput && <button type="button" aria-label={t('clearSearch')} onClick={clearSearch}>
                    <XIcon aria-hidden/>
                </button>}
                <button type="button" aria-label={t('refresh')} onClick={() => {
                    setLabelsTick(value => value + 1);
                    setReloadTick(value => value + 1);
                }}>
                    <ArrowClockwiseIcon aria-hidden/>
                </button>
            </form>
            <div className={styles.mobileFolders}>
                <button type="button" onClick={() => setView('folders')}>{t('foldersLabel')}</button>
                <button type="button" onClick={newMessage}>{t('newMessage')}</button>
            </div>
            {problem === 'throttled' && <p className={styles.banner} role="status">{t('errors.throttled')}</p>}
            {problem === 'error' && <p className={styles.banner} role="alert">{t('errors.generic')}</p>}
            {listLoading
                ? <p className={styles.state} role="status">{t('loading')}</p>
                : list && list.threads.length === 0
                    ? <p className={styles.state}>{query ? t('emptySearch') : t('emptyList')}</p>
                    : list && <ThreadList threads={list.threads}
                                          selectedId={selectedId}
                                          hasMore={list.next !== null}
                                          loadingMore={list.loadingMore}
                                          onLoadMore={loadMore}
                                          onSelect={selectThread}
                                          onStar={item => toggleStar(item.id, item.starred)}/>}
        </section>
        <section className={styles.readCol} aria-label={t('readingLabel')}>
            {thread
                ? <ReadingPane key={thread.id}
                               thread={thread}
                               inTrash={inTrash}
                               imagesShown={imagesShown}
                               onBack={() => setView('list')}
                               onAction={act}
                               onCompose={startCompose}
                               onEditDraft={() => void editDraft()}
                               onShowImages={() => setImagesFor(thread.id)}/>
                : <div className={styles.placeholder}>
                    {selectedId && !threadFailed
                        ? <p role="status">{t('loading')}</p>
                        : <EmptyState icon={<EnvelopeSimpleOpenIcon aria-hidden weight="duotone"/>}
                                      title={threadFailed ? t('errors.generic') : t('noSelection')}/>}
                </div>}
        </section>
        {notice && <p className={styles.toast} role="status">{notice}</p>}
        {compose && <MailComposer key={compose.key}
                                  init={compose.init}
                                  onClose={() => setCompose(null)}
                                  onSent={() => {
                                      setCompose(null);
                                      flash(t('compose.sent'));
                                      setLabelsTick(value => value + 1);
                                      setReloadTick(value => value + 1);
                                  }}/>}
    </div>;
}
