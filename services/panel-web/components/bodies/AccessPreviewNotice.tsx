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

import React, { useEffect, useState } from "react";
import { useTranslations } from "next-intl";
import { accessPreviewAction } from "@/app/actions/bodyComposition";
import { Notice } from "@/components/page/Page";
import type { AccessPreview } from "@/panel-api/members/bodyCompositionTypes";

/**
 * "What will happen" before a function is granted or ended, in plain words: groups, mailboxes, Chat spaces and what
 * the function allows in the Panel. The facts come from the API; nothing is decided here.
 */
export default function AccessPreviewNotice({bodyId, memberTypeId, memberName, mode}: {
    bodyId: number;
    memberTypeId: number;
    memberName: string;
    mode: 'grant' | 'revoke';
}) {
    const t = useTranslations('bodyComposition');
    const [loaded, setLoaded] = useState<{ key: string; preview: AccessPreview | null } | null>(null);
    const key = `${bodyId}:${memberTypeId}`;

    useEffect(() => {
        let cancelled = false;
        accessPreviewAction(bodyId, memberTypeId).then(outcome => {
            if (!cancelled) {
                setLoaded({key, preview: outcome.ok ? (outcome.data ?? null) : null});
            }
        });
        return () => {
            cancelled = true;
        };
    }, [bodyId, memberTypeId, key]);

    if (!loaded || loaded.key !== key) {
        return <Notice tone="muted" role="status">{t('preview.loading')}</Notice>;
    }
    if (!loaded.preview) {
        return <Notice tone="warning" role="status">{t('preview.failed')}</Notice>;
    }

    const preview = loaded.preview;
    const items: string[] = [];

    if (preview.mainGroup) {
        items.push(t('preview.mainGroup', {address: preview.mainGroup}));
    }
    for (const resource of preview.linkedResources) {
        items.push(t(`preview.${resource.kind}` as 'preview.GOOGLE_GROUP', {
            address: resource.address,
            name: resource.label || resource.address,
        }));
    }
    for (const space of preview.chatSpaces) {
        items.push(t('preview.chat', {name: space.displayName}));
    }
    if (preview.permissions.length > 0) {
        const list = preview.permissions.map(p => `${t(`permissions.${p.permission}` as 'permissions.FEES_READ')} (${
            t(`scopes.${p.scope}` as 'scopes.BODY')})`).join(', ');
        items.push(t('preview.panel', {list}));
    }
    if (items.length === 0) {
        items.push(t('preview.nothing'));
    }

    const syncKey = preview.syncMode === 'LIVE' ? 'syncOn' : preview.syncMode === 'DRY_RUN' ? 'syncDry' : 'syncOff';

    return <Notice tone="info" role="status">
        <p><strong>{t(mode === 'grant' ? 'preview.grantIntro' : 'preview.revokeIntro', {name: memberName})}</strong></p>
        <ul>{items.map(item => <li key={item}>{item}</li>)}</ul>
        {mode === 'revoke' && <p>{t('preview.revokeNote')}</p>}
        <p>{t(`preview.${syncKey}` as 'preview.syncOn')}</p>
    </Notice>;
}
