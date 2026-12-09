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
import { useTranslations } from "next-intl";
import {
    ArrowClockwiseIcon,
    ChatCircleDotsIcon,
    MagnifyingGlassIcon,
    PlugsConnectedIcon,
    PlusIcon,
    XIcon,
} from "@phosphor-icons/react/ssr";
import { requestGoogleConsent } from "@/auth/googleGrant";
import Conversation, { ConversationProblem } from "@/components/chat/Conversation";
import SpaceList from "@/components/chat/SpaceList";
import TeamList, { channelLabel, type TeamChannel, type TeamGroup } from "@/components/chat/TeamList";
import PersonPicker from "@/components/chat/PersonPicker";
import { ChatError, fetchSpaces, fetchTeams, openDirect } from "@/components/chat/chatClient";
import { mergeSpaces, sortSpaces } from "@/components/chat/format";
import { EmptyState } from "@/components/ui/Blocks";
import type { ChatSpace, ChatTeam } from "@/panel-api/chat/types";
import styles from "./Chat.module.scss";

const POLL_MS = 30_000;

type Problem = ConversationProblem | null;
type View = 'list' | 'conversation';
type Tab = 'teams' | 'chats';
const TONES = 3;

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
    const [tab, setTab] = useState<Tab>('teams');
    const [teams, setTeams] = useState<ChatTeam[]>([]);
    const [composing, setComposing] = useState(false);
    const [email, setEmail] = useState('');
    const [opening, setOpening] = useState(false);
    const [directError, setDirectError] = useState(false);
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
                setTab('chats');
                setSelected(result.space);
                setView('conversation');
                setTick(value => value + 1);
            })
            .catch(error => setListProblem(problemOf(error)));
    }, [directEmail]);

    const openByEmail = (picked?: { email: string; name: string | null }) => {
        const address = (picked?.email ?? email).trim();
        const shown = picked?.name ?? address;
        if (!address || opening) {
            return;
        }
        setOpening(true);
        setDirectError(false);
        openDirect(address)
            .then(result => {
                setExtra(current => [
                    {name: result.space, displayName: shown, type: 'DIRECT_MESSAGE', unread: false},
                    ...current.filter(space => space.name !== result.space),
                ]);
                setTab('chats');
                setSelected(result.space);
                setView('conversation');
                setComposing(false);
                setEmail('');
                setListProblem(null);
                setTick(value => value + 1);
            })
            .catch(error => {
                const kind = problemOf(error);
                if (kind === 'error') {
                    setDirectError(true);
                } else {
                    setListProblem(kind);
                }
            })
            .finally(() => setOpening(false));
    };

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

    const channelKey = useMemo(() => all
        .filter(space => space.type === 'SPACE')
        .map(space => space.name)
        .sort()
        .join('|'), [all]);

    useEffect(() => {
        if (!channelKey) {
            return;
        }
        const controller = new AbortController();
        fetchTeams(channelKey.split('|'), controller.signal)
            .then(result => setTeams(result.teams))
            .catch(() => undefined);
        return () => controller.abort();
    }, [channelKey]);

    const visible = useMemo(() => {
        const needle = filter.trim().toLocaleLowerCase();
        return needle ? all.filter(space => space.displayName.toLocaleLowerCase().includes(needle)) : all;
    }, [all, filter]);

    const channelOf = useMemo(() => {
        const map = new Map<string, TeamChannel & { group: TeamGroup }>();
        const bySpace = new Map(all.map(space => [space.name, space]));
        teams.forEach((team, index) => {
            const group: TeamGroup = {
                key: team.key,
                name: team.name,
                shortName: team.shortName,
                accessCount: team.accessCount ?? null,
                driveUrl: team.driveUrl ?? null,
                bodyId: team.bodyId ?? null,
                tone: index % TONES,
                channels: [],
            };
            for (const channel of team.channels) {
                const space = bySpace.get(channel.space);
                if (space && space.type === 'SPACE' && !map.has(space.name)) {
                    const entry = {space, label: channelLabel(space.displayName || channel.name), group};
                    group.channels.push(entry);
                    map.set(space.name, entry);
                }
            }
        });
        return map;
    }, [all, teams]);

    const teamGroups = useMemo(() => {
        const needle = filter.trim().toLocaleLowerCase();
        const seen = new Set<TeamGroup>();
        for (const entry of channelOf.values()) {
            seen.add(entry.group);
        }
        return [...seen].map(group => {
            const teamMatch = needle !== '' && group.name.toLocaleLowerCase().includes(needle);
            return {
                ...group,
                channels: needle && !teamMatch
                    ? group.channels.filter(channel => channel.label.toLocaleLowerCase().includes(needle))
                    : group.channels,
            };
        }).filter(group => group.channels.length > 0);
    }, [channelOf, filter]);

    const otherChannels = useMemo<TeamChannel[]>(() => visible
        .filter(space => space.type === 'SPACE' && !channelOf.has(space.name))
        .map(space => ({space, label: channelLabel(space.displayName || t('conversation'))})), [visible, channelOf, t]);

    const chats = useMemo(() => visible.filter(space => space.type !== 'SPACE'), [visible]);

    const unreadTeams = useMemo(() => all.some(space => space.type === 'SPACE' && space.unread && space.name !== selected), [all, selected]);
    const unreadChats = useMemo(() => all.some(space => space.type !== 'SPACE' && space.unread && space.name !== selected), [all, selected]);

    const select = useCallback((name: string) => {
        setSelected(name);
        setView('conversation');
    }, []);

    const current = all.find(space => space.name === selected) ?? null;
    const currentTeam = current ? channelOf.get(current.name)?.group ?? null : null;
    const empty = tab === 'teams' ? teamGroups.length === 0 && otherChannels.length === 0 : chats.length === 0;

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
            <div className={styles.listHead}>
                <h1>{t('title')}</h1>
                <button type="button" className={styles.newChat} aria-expanded={composing}
                        onClick={() => setComposing(value => !value)}>
                    <PlusIcon aria-hidden/>
                    {t('newChat')}
                </button>
            </div>
            {composing && <form className={styles.newChatForm} onSubmit={event => {
                event.preventDefault();
                openByEmail();
            }}>
                <PersonPicker value={email} onChange={setEmail} label={t('newChatEmail')} listLabel={t('newChatPeople')}
                              onPick={(address, name) => openByEmail({email: address, name})}/>
                <button type="submit" className={styles.smallPrimary} disabled={opening || !email.trim()}>
                    {t('newChatOpen')}
                </button>
            </form>}
            {directError && <p className={styles.banner} role="alert">{t('errors.direct')}</p>}
            <div className={styles.tabs} role="group" aria-label={t('tabs.label')}>
                <button type="button" data-active={tab === 'teams'} aria-pressed={tab === 'teams'}
                        onClick={() => setTab('teams')}>
                    {t('tabs.teams')}
                    {unreadTeams && <span className={styles.tabDot} aria-hidden/>}
                </button>
                <button type="button" data-active={tab === 'chats'} aria-pressed={tab === 'chats'}
                        onClick={() => setTab('chats')}>
                    {t('tabs.chats')}
                    {unreadChats && <span className={styles.tabDot} aria-hidden/>}
                </button>
                <Link href="/czat/wzmianki">{t('tabs.mentions')}</Link>
            </div>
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
                : empty
                    ? <p className={styles.state}>{filter ? t('emptySearch') : t('emptyList')}</p>
                    : tab === 'teams'
                        ? <TeamList groups={teamGroups} others={otherChannels} selected={selected} onSelect={select}/>
                        : <SpaceList spaces={chats} selected={selected} onSelect={select}/>}
            {next !== null && !filter && <button type="button" className={styles.more} disabled={loadingMore}
                                                 onClick={loadMore}>
                {loadingMore ? t('loadingMore') : t('moreSpaces')}
            </button>}
        </section>
        <section className={styles.readCol} aria-label={t('conversationLabel')}>
            {current
                ? <Conversation key={current.name} space={current} team={currentTeam}
                                channelName={channelOf.get(current.name)?.label ?? channelLabel(current.displayName)}
                                onRead={markLocalRead} onProblem={setConversationProblem}
                                onBack={() => setView('list')}/>
                : <div className={styles.placeholder}>
                    <EmptyState icon={<ChatCircleDotsIcon aria-hidden weight="duotone"/>} title={t('noSelection')}/>
                </div>}
        </section>
    </div>;
}
