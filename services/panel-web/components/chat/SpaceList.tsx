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
import { useLocale, useTranslations } from "next-intl";
import { HashIcon, UsersThreeIcon } from "@phosphor-icons/react/ssr";
import Avatar from "@/components/ui/Avatar";
import { formatListTime } from "@/components/chat/format";
import type { ChatSpace, ChatSpaceType } from "@/panel-api/chat/types";
import styles from "./Chat.module.scss";

const SECTIONS: { type: ChatSpaceType; key: 'direct' | 'group' | 'space' }[] = [
    {type: 'DIRECT_MESSAGE', key: 'direct'},
    {type: 'GROUP_CHAT', key: 'group'},
    {type: 'SPACE', key: 'space'},
];

function Glyph({space, label}: { space: ChatSpace; label: string }) {
    if (space.type === 'SPACE') {
        return <span className={styles.glyph}><HashIcon aria-hidden/></span>;
    }
    if (space.type === 'GROUP_CHAT') {
        return <span className={styles.glyph}><UsersThreeIcon aria-hidden/></span>;
    }
    return <Avatar name={label} size={32}/>;
}

export default function SpaceList({spaces, selected, hasMore, loadingMore, onLoadMore, onSelect}: {
    spaces: ChatSpace[];
    selected: string | null;
    hasMore: boolean;
    loadingMore: boolean;
    onLoadMore: () => void;
    onSelect: (name: string) => void;
}) {
    const t = useTranslations('chat');
    const locale = useLocale();

    return <div className={styles.spaces}>
        {SECTIONS.map(section => {
            const items = spaces.filter(space => space.type === section.type);
            if (items.length === 0) {
                return null;
            }
            return <section key={section.type} aria-label={t(`sections.${section.key}`)}>
                <h2 className={styles.sectionHeading}>{t(`sections.${section.key}`)}</h2>
                <ul className={styles.spaceItems}>
                    {items.map(space => {
                        const label = space.displayName || t('conversation');
                        const unread = space.unread && space.name !== selected;
                        return <li key={space.name}>
                            <button type="button" className={styles.space}
                                    data-selected={space.name === selected}
                                    data-unread={unread}
                                    aria-current={space.name === selected ? 'true' : undefined}
                                    onClick={() => onSelect(space.name)}>
                                <Glyph space={space} label={label}/>
                                <span className={styles.spaceName}>{label}</span>
                                <time className={styles.spaceTime} dateTime={space.lastActiveTime ?? undefined}>
                                    {formatListTime(space.lastActiveTime, locale)}
                                </time>
                                {unread && <span className={styles.dot} role="img" aria-label={t('unread')}/>}
                            </button>
                        </li>;
                    })}
                </ul>
            </section>;
        })}
        {hasMore && <button type="button" className={styles.more} disabled={loadingMore} onClick={onLoadMore}>
            {loadingMore ? t('loadingMore') : t('moreSpaces')}
        </button>}
    </div>;
}
