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

import React, { useCallback, useEffect, useEffectEvent, useMemo, useRef, useState } from "react";
import Link from "next/link";
import { useLocale, useTranslations } from "next-intl";
import { ArrowLeftIcon, CaretDownIcon, CaretUpIcon, ShieldCheckIcon, XIcon } from "@phosphor-icons/react/ssr";
import Avatar from "@/components/ui/Avatar";
import Composer from "@/components/chat/Composer";
import MessageItem, { MessageHandlers } from "@/components/chat/MessageItem";
import type { TeamGroup } from "@/components/chat/TeamList";
import {
    addReaction,
    ChatError,
    editMessage,
    fetchMessages,
    fetchReactions,
    markRead,
    removeMessage,
    removeReaction,
    sendMessage,
    type SendOptions,
} from "@/components/chat/chatClient";
import { applyReaction, formatTime, groupMessages, mergeFirstPage, mergeOlder, timeOf } from "@/components/chat/format";
import { MAX_CHAT_BYTES, MAX_CHAT_FILES, type ChatMessage, type ChatSpace } from "@/panel-api/chat/types";
import styles from "./Chat.module.scss";

const POLL_MS = 10_000;
const STICK_PX = 96;

export type ConversationProblem = 'grant' | 'throttled' | 'error';

function problemOf(error: unknown): ConversationProblem {
    if (error instanceof ChatError) {
        if (error.code === 'GOOGLE_GRANT_REQUIRED' || error.status === 409) {
            return 'grant';
        }
        if (error.code === 'CHAT_THROTTLED' || error.status === 503) {
            return 'throttled';
        }
    }
    return 'error';
}

function isAbort(error: unknown): boolean {
    return error instanceof DOMException && error.name === 'AbortError';
}

export default function Conversation({space, team, channelName, onRead, onProblem, onBack}: {
    space: ChatSpace;
    team: TeamGroup | null;
    channelName: string;
    onRead: (name: string) => void;
    onProblem: (problem: ConversationProblem | null) => void;
    onBack: () => void;
}) {
    const t = useTranslations('chat');
    const locale = useLocale();
    const [messages, setMessages] = useState<ChatMessage[]>([]);
    const [next, setNext] = useState<string | null>(null);
    const [loaded, setLoaded] = useState(false);
    const [loadingOlder, setLoadingOlder] = useState(false);
    const [text, setText] = useState('');
    const [sending, setSending] = useState(false);
    const [files, setFiles] = useState<File[]>([]);
    const [replyFiles, setReplyFiles] = useState<File[]>([]);
    const [quote, setQuote] = useState<ChatMessage | null>(null);
    const [replyText, setReplyText] = useState('');
    const [replying, setReplying] = useState(false);
    const [openKey, setOpenKey] = useState<string | null>(null);
    const [open, setOpen] = useState<Set<string>>(new Set());
    const [notice, setNotice] = useState<string | null>(null);
    const [tick, setTick] = useState(0);
    const scroller = useRef<HTMLDivElement | null>(null);
    const stick = useRef(true);
    const known = useRef<Set<string>>(new Set());
    const noticeTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
    const reactionTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
    const isChannel = space.type === 'SPACE';
    const groups = useMemo(() => groupMessages(messages), [messages]);
    const threads = useMemo(() => groups
        .map(group => ({group, last: group.replies.length > 0 ? group.replies[group.replies.length - 1] : group.root}))
        .sort((a, b) => timeOf(b.last.createTime) - timeOf(a.last.createTime)), [groups]);
    const openGroup = openKey ? groups.find(group => (group.root.thread || group.root.name) === openKey) ?? null : null;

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
        if (reactionTimer.current) {
            clearTimeout(reactionTimer.current);
        }
    }, []);

    const reportRead = useEffectEvent(() => {
        markRead(space.name).then(() => onRead(space.name)).catch(() => undefined);
    });

    const applyFirstPage = useEffectEvent((page: ChatMessage[], token: string | null, initial: boolean) => {
        const fresh = page.some(message => !known.current.has(message.name));
        for (const message of page) {
            known.current.add(message.name);
        }
        setMessages(current => (initial ? page : mergeFirstPage(current, page)));
        if (initial) {
            setNext(token);
            setLoaded(true);
        }
        onProblem(null);
        if (initial || fresh) {
            reportRead();
        }
    });

    const failed = useEffectEvent((error: unknown, initial: boolean) => {
        onProblem(problemOf(error));
        if (initial) {
            setLoaded(true);
        }
    });

    useEffect(() => {
        const controller = new AbortController();
        fetchMessages(space.name, null, controller.signal)
            .then(page => applyFirstPage(page.messages, page.nextPageToken ?? null, true))
            .catch(error => {
                if (!isAbort(error)) {
                    failed(error, true);
                }
            });
        return () => controller.abort();
    }, [space.name]);

    useEffect(() => {
        let controller: AbortController | null = null;
        const timer = setInterval(() => {
            if (document.visibilityState !== 'visible') {
                return;
            }
            controller?.abort();
            controller = new AbortController();
            fetchMessages(space.name, null, controller.signal)
                .then(page => applyFirstPage(page.messages, page.nextPageToken ?? null, false))
                .catch(error => {
                    if (!isAbort(error)) {
                        failed(error, false);
                    }
                });
        }, POLL_MS);
        return () => {
            clearInterval(timer);
            controller?.abort();
        };
    }, [space.name]);

    useEffect(() => {
        if (tick === 0) {
            return;
        }
        const controller = new AbortController();
        fetchMessages(space.name, null, controller.signal)
            .then(page => applyFirstPage(page.messages, page.nextPageToken ?? null, false))
            .catch(() => undefined);
        return () => controller.abort();
    }, [space.name, tick]);

    useEffect(() => {
        const element = scroller.current;
        if (element && !isChannel && stick.current) {
            element.scrollTop = element.scrollHeight;
        }
    }, [messages, loaded, open, isChannel]);

    const onScroll = () => {
        const element = scroller.current;
        if (element) {
            stick.current = element.scrollHeight - element.scrollTop - element.clientHeight < STICK_PX;
        }
    };

    const loadOlder = () => {
        if (!next || loadingOlder) {
            return;
        }
        setLoadingOlder(true);
        stick.current = false;
        fetchMessages(space.name, next)
            .then(page => {
                for (const message of page.messages) {
                    known.current.add(message.name);
                }
                setMessages(current => mergeOlder(current, page.messages));
                setNext(page.nextPageToken ?? null);
            })
            .catch(() => flash(t('errors.action')))
            .finally(() => setLoadingOlder(false));
    };

    const post = (body: string, options: SendOptions, done: () => void, finish: () => void) => {
        sendMessage(space.name, body, options)
            .then(sent => {
                known.current.add(sent.name);
                setMessages(current => (current.some(item => item.name === sent.name) ? current : [...current, sent]));
                done();
                onProblem(null);
            })
            .catch(error => {
                const problem = problemOf(error);
                if (error instanceof ChatError && error.status === 413) {
                    flash(t('errors.tooLarge'));
                } else if (problem === 'error') {
                    flash(t('errors.send'));
                } else {
                    onProblem(problem);
                }
            })
            .finally(finish);
    };

    const tooLarge = (list: File[]) => list.length > MAX_CHAT_FILES
        || list.reduce((sum, file) => sum + file.size, 0) > MAX_CHAT_BYTES;

    const submit = () => {
        const body = text.trim();
        if ((!body && files.length === 0) || sending) {
            return;
        }
        if (tooLarge(files)) {
            flash(t('errors.tooLarge'));
            return;
        }
        setSending(true);
        post(body, {files, quote: quote?.name}, () => {
            stick.current = true;
            setText('');
            setFiles([]);
            setQuote(null);
            if (isChannel && scroller.current) {
                scroller.current.scrollTop = 0;
            }
        }, () => setSending(false));
    };

    const submitReply = () => {
        const body = replyText.trim();
        if ((!body && replyFiles.length === 0) || replying || !openGroup) {
            return;
        }
        if (tooLarge(replyFiles)) {
            flash(t('errors.tooLarge'));
            return;
        }
        setReplying(true);
        post(body, {thread: openGroup.root.thread || undefined, files: replyFiles}, () => {
            setReplyText('');
            setReplyFiles([]);
        }, () => setReplying(false));
    };

    const handlers: MessageHandlers = {
        onReply: message => {
            if (isChannel) {
                setOpenKey(message.thread || message.name);
            } else {
                setQuote(message);
            }
        },
        onEdit: async (message, body) => {
            try {
                const updated = await editMessage(message.name, body);
                setMessages(current => current.map(item => (item.name === message.name
                    ? {...item, text: updated.text || body, formattedText: updated.formattedText || body, lastUpdateTime: updated.lastUpdateTime ?? new Date().toISOString()}
                    : item)));
            } catch (error) {
                flash(t('errors.action'));
                throw error;
            }
        },
        onDelete: message => {
            if (!window.confirm(t('confirmDelete'))) {
                return;
            }
            removeMessage(message.name)
                .then(() => setMessages(current => current.filter(item => item.name !== message.name)))
                .catch(() => flash(t('errors.action')));
        },
        onReact: (message, emoji) => {
            const had = message.reactions.some(reaction => reaction.emoji === emoji && reaction.mine);
            const patch = (add: boolean) => setMessages(current => current.map(item => (item.name === message.name
                ? {...item, reactions: applyReaction(item.reactions, emoji, add)}
                : item)));
            patch(!had);
            (had ? removeReaction(message.name, emoji) : addReaction(message.name, emoji))
                .then(() => {
                    reactionTimer.current = setTimeout(() => setTick(value => value + 1), 1500);
                })
                .catch(() => {
                    patch(had);
                    flash(t('errors.react'));
                });
        },
        onWho: async message => {
            const details = await fetchReactions(message.name);
            const known = new Map(messages.map(item => [item.sender.name, item.sender.displayName]));
            return details.map(detail => ({
                emoji: detail.emoji,
                names: detail.users.map(user => (user.mine
                    ? t('you')
                    : user.displayName || known.get(user.name) || t('someone'))),
            }));
        },
    };

    const toggle = (key: string) => setOpen(current => {
        const copy = new Set(current);
        if (!copy.delete(key)) {
            copy.add(key);
        }
        return copy;
    });

    if (!isChannel) {
        return <div className={styles.conversation}>
            <header className={styles.conversationHead}>
                <button type="button" className={styles.backButton} onClick={onBack}>{t('back')}</button>
                <h1>{space.displayName || t('conversation')}</h1>
            </header>
            <div ref={scroller} className={styles.messages} onScroll={onScroll} aria-live="polite">
                {!loaded && <p className={styles.state} role="status">{t('loading')}</p>}
                {loaded && next && <button type="button" className={styles.older} disabled={loadingOlder}
                                           onClick={loadOlder}>
                    {loadingOlder ? t('loadingMore') : t('olderMessages')}
                </button>}
                {loaded && groups.length === 0 && <p className={styles.state}>{t('emptyMessages')}</p>}
                {groups.map(group => {
                    const key = group.root.thread || group.root.name;
                    const expanded = open.has(key);
                    return <div key={group.root.name} className={styles.group}>
                        <MessageItem message={group.root} handlers={handlers}/>
                        {group.replies.length > 0 && <button type="button" className={styles.threadToggle}
                                                            aria-expanded={expanded} onClick={() => toggle(key)}>
                            {expanded ? <CaretUpIcon aria-hidden/> : <CaretDownIcon aria-hidden/>}
                            {t('replies', {count: group.replies.length})}
                        </button>}
                        {expanded && group.replies.length > 0 && <div className={styles.replies}>
                            {group.replies.map(reply => <MessageItem key={reply.name} message={reply}
                                                                     handlers={handlers}/>)}
                        </div>}
                    </div>;
                })}
            </div>
            {notice && <p className={styles.toast} role="status">{notice}</p>}
            <Composer value={text} onChange={setText} onSubmit={submit} sending={sending}
                      placeholder={t('placeholder')} sendLabel={t('send')}
                      files={files} onFiles={setFiles} attachLabel={t('attach')} removeLabel={t('removeFile')}
                      replyLabel={quote ? t('replyTo', {name: quote.sender.displayName || t('unknownSender')}) : null}
                      cancelReplyLabel={t('cancelReply')} onCancelReply={() => setQuote(null)}/>
        </div>;
    }

    const heading = `# ${channelName}`;
    const newThread = t('channel.newThread', {channel: channelName});

    return <div className={styles.conversation} data-thread={openGroup ? 'open' : 'closed'}>
        <header className={styles.channelHead}>
            <button type="button" className={styles.backButton} onClick={onBack}>{t('back')}</button>
            <div className={styles.channelTitle}>
                {team && <span>{team.name}</span>}
                <h1>{heading}</h1>
            </div>
            <nav className={styles.channelTabs} aria-label={t('channel.views')}>
                <span aria-current="page">{t('channel.threads')}</span>
                {team?.driveUrl && <a href={team.driveUrl} target="_blank" rel="noopener noreferrer">
                    {t('channel.files')}
                </a>}
                {team?.bodyId != null && <Link href={`/bodies/${team.bodyId}`}>{t('channel.page')}</Link>}
            </nav>
            {team && team.accessCount !== null && <span className={styles.accessBadge}>
                <ShieldCheckIcon aria-hidden/>
                {t('channel.access', {team: team.name, count: team.accessCount})}
            </span>}
        </header>
        <div className={styles.channelBody}>
            <div className={styles.channelMain}>
                <div ref={scroller} className={styles.threads} aria-live="polite">
                    {!loaded && <p className={styles.state} role="status">{t('loading')}</p>}
                    {loaded && threads.length === 0 && <p className={styles.state}>{t('channel.emptyThreads')}</p>}
                    {threads.map(({group, last}) => {
                        const key = group.root.thread || group.root.name;
                        const sender = group.root.sender.displayName || t('unknownSender');
                        return <button type="button" key={group.root.name} className={styles.threadCard}
                                       data-selected={openKey === key}
                                       aria-pressed={openKey === key}
                                       onClick={() => setOpenKey(key)}>
                            <Avatar name={sender} size={36}/>
                            <span className={styles.threadCardBody}>
                                <span className={styles.threadCardHead}>
                                    <strong>{sender}</strong>
                                    <time dateTime={group.root.createTime ?? undefined}>
                                        {formatTime(group.root.createTime, locale)}
                                    </time>
                                </span>
                                <span className={styles.threadCardText}>
                                    {group.root.text || (group.root.attachments.length > 0 ? t('attachment') : '')}
                                </span>
                                {group.replies.length > 0 && <span className={styles.threadCardMeta}>
                                    <strong>{t('replies', {count: group.replies.length})}</strong>
                                    <span>{t('channel.lastReply', {time: formatTime(last.createTime, locale)})}</span>
                                </span>}
                            </span>
                        </button>;
                    })}
                    {loaded && next && <button type="button" className={styles.older} disabled={loadingOlder}
                                               onClick={loadOlder}>
                        {loadingOlder ? t('loadingMore') : t('channel.olderThreads')}
                    </button>}
                </div>
                {notice && <p className={styles.toast} role="status">{notice}</p>}
                <Composer value={text} onChange={setText} onSubmit={submit} sending={sending}
                          placeholder={newThread} sendLabel={t('send')}
                          files={files} onFiles={setFiles} attachLabel={t('attach')} removeLabel={t('removeFile')}/>
            </div>
            {openGroup && <aside className={styles.threadPanel} aria-label={t('channel.threadTitle')}>
                <div className={styles.threadPanelHead}>
                    <button type="button" className={styles.threadBack} aria-label={t('channel.closeThread')}
                            onClick={() => setOpenKey(null)}>
                        <ArrowLeftIcon aria-hidden/>
                    </button>
                    <h2>{t('channel.threadTitle')}</h2>
                    <button type="button" className={styles.threadClose} aria-label={t('channel.closeThread')}
                            onClick={() => setOpenKey(null)}>
                        <XIcon aria-hidden/>
                    </button>
                </div>
                <div className={styles.threadMessages}>
                    <MessageItem message={openGroup.root} handlers={handlers}/>
                    {openGroup.replies.map(reply => <MessageItem key={reply.name} message={reply} handlers={handlers}/>)}
                </div>
                <Composer value={replyText} onChange={setReplyText} onSubmit={submitReply} sending={replying}
                          placeholder={t('channel.replyPlaceholder')} sendLabel={t('send')}
                          files={replyFiles} onFiles={setReplyFiles} attachLabel={t('attach')}
                          removeLabel={t('removeFile')}/>
            </aside>}
        </div>
    </div>;
}
