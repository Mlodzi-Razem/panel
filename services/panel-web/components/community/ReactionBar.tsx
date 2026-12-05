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
import { SmileyIcon } from "@phosphor-icons/react/ssr";
import { reactAction } from "@/app/actions/community";
import type { CommunityReaction } from "@/panel-api/community/community";
import styles from "./Kawiarnia.module.scss";

const EMOJI = ["👍", "❤️", "😂", "🎉", "👀", "🙏"] as const;

export default function ReactionBar({messageId, reactions, enabled}: {
    messageId: string;
    reactions: CommunityReaction[];
    enabled: boolean;
}) {
    const t = useTranslations('kawiarnia');
    const [pending, start] = React.useTransition();
    const [failed, setFailed] = React.useState(false);
    const [picker, setPicker] = React.useState(false);

    const react = (emoji: string) => start(async () => {
        setPicker(false);
        const result = await reactAction(messageId, emoji);
        setFailed(!result.ok);
    });

    if (!enabled && reactions.length === 0) {
        return null;
    }

    return <div className={styles.reactionBar} role="group" aria-label={t('react')}>
        {reactions.map(reaction => {
            const clickable = enabled && (EMOJI as readonly string[]).includes(reaction.emoji);
            return clickable
                ? <button key={reaction.emoji} type="button" disabled={pending}
                          aria-label={`${t('react')} ${reaction.emoji}`} onClick={() => react(reaction.emoji)}>
                    <span aria-hidden>{reaction.emoji}</span> {reaction.count}
                </button>
                : <span key={reaction.emoji} className={styles.reactionChip}>
                    <span aria-hidden>{reaction.emoji}</span> {reaction.count}
                </span>;
        })}
        {enabled && <button type="button" disabled={pending} aria-label={t('addReaction')} aria-expanded={picker}
                            onClick={() => setPicker(value => !value)}>
            <SmileyIcon aria-hidden/>
        </button>}
        {picker && EMOJI.map(emoji => <button key={emoji} type="button" disabled={pending}
                                              aria-label={`${t('react')} ${emoji}`} onClick={() => react(emoji)}>
            {emoji}
        </button>)}
        {failed && <span role="alert">{t('reactFailed')}</span>}
    </div>;
}
