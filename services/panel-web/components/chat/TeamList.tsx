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
import { useTranslations } from "next-intl";
import { HashIcon } from "@phosphor-icons/react/ssr";
import type { ChatSpace } from "@/panel-api/chat/types";
import styles from "./Chat.module.scss";

export type TeamChannel = { space: ChatSpace; label: string };

export type TeamGroup = {
    key: string;
    name: string;
    shortName: string;
    accessCount: number | null;
    driveUrl: string | null;
    bodyId: number | null;
    tone: number;
    channels: TeamChannel[];
};

export function channelLabel(raw: string): string {
    return raw.replace(/^#\s*/, '').trim();
}

function ChannelRow({channel, selected, onSelect}: {
    channel: TeamChannel;
    selected: string | null;
    onSelect: (name: string) => void;
}) {
    const t = useTranslations('chat');
    const unread = channel.space.unread && channel.space.name !== selected;
    return <li>
        <button type="button" className={styles.channel}
                data-selected={channel.space.name === selected}
                data-unread={unread}
                aria-current={channel.space.name === selected ? 'true' : undefined}
                onClick={() => onSelect(channel.space.name)}>
            <HashIcon aria-hidden/>
            <span className={styles.spaceName}>{channel.label}</span>
            {unread && <span className={styles.dot} role="img" aria-label={t('unread')}/>}
        </button>
    </li>;
}

export default function TeamList({groups, others, selected, onSelect}: {
    groups: TeamGroup[];
    others: TeamChannel[];
    selected: string | null;
    onSelect: (name: string) => void;
}) {
    const t = useTranslations('chat');

    return <div className={styles.spaces}>
        {groups.map(group => <section key={group.key} className={styles.team} aria-label={group.name}>
            <h2 className={styles.teamHeading}>
                <span className={styles.teamTile} data-tone={group.tone} aria-hidden>{group.shortName}</span>
                <span>{group.name}</span>
            </h2>
            <ul className={styles.spaceItems}>
                {group.channels.map(channel => <ChannelRow key={channel.space.name} channel={channel}
                                                           selected={selected} onSelect={onSelect}/>)}
            </ul>
        </section>)}
        {others.length > 0 && <section className={styles.team} aria-label={t('otherChannels')}>
            <h2 className={styles.teamHeading}>
                <span className={styles.teamTile} data-tone={3} aria-hidden>#</span>
                <span>{t('otherChannels')}</span>
            </h2>
            <ul className={styles.spaceItems}>
                {others.map(channel => <ChannelRow key={channel.space.name} channel={channel}
                                                   selected={selected} onSelect={onSelect}/>)}
            </ul>
        </section>}
    </div>;
}
