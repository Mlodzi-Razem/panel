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
import { clearBestAnswerAction, markBestAnswerAction } from "@/app/actions/community";
import ActionButton from "@/components/form/ActionButton";

export function MarkBestAnswer({threadId, replyId}: { threadId: string; replyId: string }) {
    const t = useTranslations('kawiarnia');
    return <ActionButton action={() => markBestAnswerAction(threadId, replyId)} label={t('markBest')} variant="outline"/>;
}

export function ClearBestAnswer({threadId}: { threadId: string }) {
    const t = useTranslations('kawiarnia');
    return <ActionButton action={() => clearBestAnswerAction(threadId)} label={t('clearBest')} variant="ghost"
                         confirmMessage={t('clearBestConfirm')}/>;
}
