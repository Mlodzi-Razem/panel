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
import { useTranslations } from "next-intl";
import { CaretDownIcon, CaretUpIcon, PaperPlaneRightIcon, XIcon } from "@phosphor-icons/react/ssr";
import MessageItem, { MessageHandlers } from "@/components/chat/MessageItem";
import {
    addReaction,
    ChatError,
    editMessage,
    fetchMessages,
    markRead,
    removeMessage,
    removeReaction,
    sendMessage,
} from "@/components/chat/chatClient";
import { groupMessages, mergeFirstPage, mergeOlder } from "@/components/chat/format";
import type { ChatMessage, ChatSpace } from "@/panel-api/chat/types";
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

export default function Conversation({space, onRead, onProblem, onBack}: {
    space: ChatSpace;
    onRead: (name: string) => void;
    onProblem: (problem: ConversationProblem | null) => void;
    onBack: () => void;
}) {
    const t = useTranslations('chat');
    const [messages, setMessages] = useState<ChatMessage[]>([]);
    const [next, setNext] = useState<string | null>(null);
    const [loaded, setLoaded] = useState(false);
    const [loadingOlder, setLoadingOlder] = useState(false);
    const [text, setText] = useState('');
    const [sending, setSending] = useState(false);
    const [replyTo, setReplyTo] = useState<ChatMessage | null>(null);
    const [open, setOpen] = useState<Set<string>>(new Set());
    const [notice, setNotice] = useState<string | null>(null);
    const [tick, setTick] = useState(0);
    const scroller = useRef<HTMLDivElement | null>(null);
    const stick = useRef(true);
    const known = useRef<Set<string>>(new Set());
    const noticeTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
    const canReply = space.type === 'SPACE';
    const groups = useMemo(() => groupMessages(messages), [messages]);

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
        if (element && stick.current) {
            element.scrollTop = element.scrollHeight;
        }
    }, [messages, loaded, open]);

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

    const submit = () => {
        const body = text.trim();
        if (!body || sending) {
            return;
        }
        setSending(true);
        sendMessage(space.name, body, replyTo?.thread || undefined)
            .then(sent => {
                known.current.add(sent.name);
                stick.current = true;
                setMessages(current => (current.some(item => item.name === sent.name) ? current : [...current, sent]));
                setText('');
                setReplyTo(null);
                onProblem(null);
            })
            .catch(error => {
                const problem = problemOf(error);
                if (problem === 'error') {
                    flash(t('errors.send'));
                } else {
                    onProblem(problem);
                }
            })
            .finally(() => setSending(false));
    };

    const handlers: MessageHandlers = {
        onReply: message => {
            setReplyTo(message);
            setOpen(current => new Set(current).add(message.thread || message.name));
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
            addReaction(message.name, emoji)
                .catch(error => {
                    if (error instanceof ChatError && error.status === 400) {
                        return removeReaction(message.name, emoji);
                    }
                    throw error;
                })
                .then(() => setTick(value => value + 1))
                .catch(() => flash(t('errors.action')));
        },
    };

    const toggle = (key: string) => setOpen(current => {
        const copy = new Set(current);
        if (!copy.delete(key)) {
            copy.add(key);
        }
        return copy;
    });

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
                    <MessageItem message={group.root} canReply={canReply} handlers={handlers}/>
                    {group.replies.length > 0 && <button type="button" className={styles.threadToggle}
                                                        aria-expanded={expanded} onClick={() => toggle(key)}>
                        {expanded ? <CaretUpIcon aria-hidden/> : <CaretDownIcon aria-hidden/>}
                        {t('replies', {count: group.replies.length})}
                    </button>}
                    {expanded && group.replies.length > 0 && <div className={styles.replies}>
                        {group.replies.map(reply => <MessageItem key={reply.name} message={reply}
                                                                 canReply={canReply} handlers={handlers}/>)}
                    </div>}
                </div>;
            })}
        </div>
        {notice && <p className={styles.toast} role="status">{notice}</p>}
        <form className={styles.composer} onSubmit={event => {
            event.preventDefault();
            submit();
        }}>
            {replyTo && <div className={styles.replyChip}>
                <span>{t('replyTo', {name: replyTo.sender.displayName || t('unknownSender')})}</span>
                <button type="button" aria-label={t('cancelReply')} onClick={() => setReplyTo(null)}>
                    <XIcon aria-hidden/>
                </button>
            </div>}
            <div className={styles.composerRow}>
                <textarea value={text} rows={1} maxLength={32000} placeholder={t('placeholder')}
                          aria-label={t('placeholder')}
                          onChange={event => setText(event.target.value)}
                          onKeyDown={event => {
                              if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
                                  event.preventDefault();
                                  submit();
                              }
                          }}/>
                <button type="submit" className={styles.send} disabled={sending || !text.trim()}
                        aria-label={t('send')}>
                    <PaperPlaneRightIcon aria-hidden weight="fill"/>
                </button>
            </div>
        </form>
    </div>;
}
