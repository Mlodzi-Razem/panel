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
import { reactAction } from "@/app/actions/community";
import styles from "./Kawiarnia.module.scss";

const EMOJI = ["👍", "❤️", "😂", "🎉", "👀", "🙏"] as const;

export default function ReactionBar({messageId}: { messageId: string }) {
    const t = useTranslations('kawiarnia');
    const [pending, start] = React.useTransition();
    const [failed, setFailed] = React.useState(false);

    return <div className={styles.reactionBar} role="group" aria-label={t('react')}>
        {EMOJI.map(emoji => <button key={emoji} type="button" disabled={pending} aria-label={`${t('react')} ${emoji}`}
                                    onClick={() => start(async () => {
                                        const result = await reactAction(messageId, emoji);
                                        setFailed(!result.ok);
                                    })}>
            {emoji}
        </button>)}
        {failed && <span role="alert">{t('reactFailed')}</span>}
    </div>;
}
