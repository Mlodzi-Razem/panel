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
import {
    ArrowClockwiseIcon,
    ChatCircleDotsIcon,
    MagnifyingGlassIcon,
    PlugsConnectedIcon,
    XIcon,
} from "@phosphor-icons/react/ssr";
import { requestGoogleConsent } from "@/auth/googleGrant";
import Conversation, { ConversationProblem } from "@/components/chat/Conversation";
import SpaceList from "@/components/chat/SpaceList";
import { ChatError, fetchSpaces, openDirect } from "@/components/chat/chatClient";
import { mergeSpaces, sortSpaces } from "@/components/chat/format";
import { EmptyState } from "@/components/ui/Blocks";
import type { ChatSpace } from "@/panel-api/chat/types";
import styles from "./Chat.module.scss";

const POLL_MS = 30_000;

type Problem = ConversationProblem | null;
type View = 'list' | 'conversation';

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

export default function Chat({directEmail}: { directEmail: string | null }) {
    const t = useTranslations('chat');
    const [spaces, setSpaces] = useState<ChatSpace[] | null>(null);
    const [next, setNext] = useState<string | null>(null);
    const [loadingMore, setLoadingMore] = useState(false);
    const [selected, setSelected] = useState<string | null>(null);
    const [extra, setExtra] = useState<ChatSpace[]>([]);
    const [filter, setFilter] = useState('');
    const [listProblem, setListProblem] = useState<Problem>(null);
    const [conversationProblem, setConversationProblem] = useState<Problem>(null);
    const [view, setView] = useState<View>('list');
    const [tick, setTick] = useState(0);
    const directDone = useRef(false);
    const firstLoad = useRef(true);

    const problem = listProblem ?? conversationProblem;

    const applyFirst = useEffectEvent((page: ChatSpace[], token: string | null) => {
        setSpaces(current => (current === null ? sortSpaces(page) : mergeSpaces(current, page)));
        if (firstLoad.current) {
            firstLoad.current = false;
            setNext(token);
        }
        setListProblem(null);
    });

    useEffect(() => {
        const controller = new AbortController();
        fetchSpaces(null, controller.signal)
            .then(page => applyFirst(page.spaces, page.nextPageToken ?? null))
            .catch(error => {
                if (!isAbort(error)) {
                    setListProblem(problemOf(error));
                    setSpaces(current => current ?? []);
                }
            });
        return () => controller.abort();
    }, [tick]);

    useEffect(() => {
        const timer = setInterval(() => {
            if (document.visibilityState === 'visible') {
                setTick(value => value + 1);
            }
        }, POLL_MS);
        return () => clearInterval(timer);
    }, []);

    useEffect(() => {
        if (!directEmail || directDone.current) {
            return;
        }
        directDone.current = true;
        openDirect(directEmail)
            .then(result => {
                setExtra(current => [
                    {name: result.space, displayName: directEmail, type: 'DIRECT_MESSAGE', unread: false},
                    ...current.filter(space => space.name !== result.space),
                ]);
                setSelected(result.space);
                setView('conversation');
                setTick(value => value + 1);
            })
            .catch(error => setListProblem(problemOf(error)));
    }, [directEmail]);

    const loadMore = useCallback(() => {
        if (!next || loadingMore) {
            return;
        }
        setLoadingMore(true);
        fetchSpaces(next)
            .then(page => {
                setSpaces(current => {
                    const known = new Set((current ?? []).map(space => space.name));
                    return sortSpaces([...(current ?? []), ...page.spaces.filter(space => !known.has(space.name))]);
                });
                setNext(page.nextPageToken ?? null);
            })
            .catch(() => setNext(null))
            .finally(() => setLoadingMore(false));
    }, [next, loadingMore]);

    const markLocalRead = useCallback((name: string) => {
        setSpaces(current => current && current.map(space => (space.name === name ? {...space, unread: false} : space)));
    }, []);

    const all = useMemo(() => {
        const known = new Set((spaces ?? []).map(space => space.name));
        return [...extra.filter(space => !known.has(space.name)), ...(spaces ?? [])];
    }, [spaces, extra]);

    const visible = useMemo(() => {
        const needle = filter.trim().toLocaleLowerCase();
        return needle ? all.filter(space => space.displayName.toLocaleLowerCase().includes(needle)) : all;
    }, [all, filter]);

    const current = all.find(space => space.name === selected) ?? null;

    if (problem === 'grant') {
        return <div className={styles.blocked}>
            <EmptyState icon={<PlugsConnectedIcon aria-hidden weight="duotone"/>} title={t('grant.title')}>
                <button type="button" className={styles.primaryButton}
                        onClick={() => void requestGoogleConsent('/czat')}>
                    {t('grant.connect')}
                </button>
            </EmptyState>
        </div>;
    }

    return <div className={styles.root} data-view={view}>
        <section className={styles.listCol} aria-label={t('listLabel')}>
            <form className={styles.search} role="search" onSubmit={event => event.preventDefault()}>
                <MagnifyingGlassIcon aria-hidden/>
                <input value={filter} onChange={event => setFilter(event.target.value)}
                       placeholder={t('searchPlaceholder')} aria-label={t('search')} maxLength={200}/>
                {filter && <button type="button" aria-label={t('clearSearch')} onClick={() => setFilter('')}>
                    <XIcon aria-hidden/>
                </button>}
                <button type="button" aria-label={t('refresh')} onClick={() => setTick(value => value + 1)}>
                    <ArrowClockwiseIcon aria-hidden/>
                </button>
            </form>
            {problem === 'throttled' && <p className={styles.banner} role="status">{t('errors.throttled')}</p>}
            {problem === 'error' && <p className={styles.banner} role="alert">{t('errors.generic')}</p>}
            {spaces === null
                ? <p className={styles.state} role="status">{t('loading')}</p>
                : visible.length === 0
                    ? <p className={styles.state}>{filter ? t('emptySearch') : t('emptyList')}</p>
                    : <SpaceList spaces={visible} selected={selected} hasMore={next !== null && !filter}
                                 loadingMore={loadingMore} onLoadMore={loadMore}
                                 onSelect={name => {
                                     setSelected(name);
                                     setView('conversation');
                                 }}/>}
        </section>
        <section className={styles.readCol} aria-label={t('conversationLabel')}>
            {current
                ? <Conversation key={current.name} space={current} onRead={markLocalRead}
                                onProblem={setConversationProblem} onBack={() => setView('list')}/>
                : <div className={styles.placeholder}>
                    <EmptyState icon={<ChatCircleDotsIcon aria-hidden weight="duotone"/>} title={t('noSelection')}/>
                </div>}
        </section>
    </div>;
}
