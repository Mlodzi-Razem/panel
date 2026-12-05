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

import React, { useState, useTransition } from "react";
import { useTranslations } from "next-intl";
import {
    addChatChannelAction,
    addLinkedResourceAction,
    removeChatChannelAction,
    removeLinkedResourceAction,
} from "@/app/actions/bodyComposition";
import styles from "@/components/bodies/Bodies.module.scss";
import Button from "@/components/button/Button";
import ActionForm, { ErrorStatus } from "@/components/form/ActionForm";
import { SelectField, TextField } from "@/components/form/Fields";
import { Badge, Muted } from "@/components/page/Page";
import type { BodyResources } from "@/panel-api/members/bodyCompositionTypes";
import { linkedResourceKinds } from "@/panel-api/members/bodyCompositionKinds";
import type { ApiError } from "@/panel-api/members/types";

export default function LinkedResourcesPanel({bodyId, resources, canManage}: {
    bodyId: number;
    resources: BodyResources;
    canManage: boolean;
}) {
    const t = useTranslations('bodyComposition.resources');
    const [error, setError] = useState<ApiError | null>(null);
    const [pending, startTransition] = useTransition();

    const remove = (resourceId: number) => {
        setError(null);
        startTransition(async () => {
            const outcome = await removeLinkedResourceAction(bodyId, resourceId);
            if (!outcome.ok) {
                setError(outcome.error);
            }
        });
    };

    const unlink = (bindingId: number) => {
        setError(null);
        startTransition(async () => {
            const outcome = await removeChatChannelAction(bodyId, bindingId);
            if (!outcome.ok) {
                setError(outcome.error);
            }
        });
    };

    return <div className={styles.resources}>
        <div>
            <h3>{t('mainGroup')}</h3>
            <p>{resources.mainGroup ? <a href={`mailto:${resources.mainGroup}`}>{resources.mainGroup}</a> : <Muted>{t('noMainGroup')}</Muted>}</p>
        </div>
        <div>
            {resources.linkedResources.length === 0
                ? <p><Muted>{t('none')}</Muted></p>
                : <ul className={styles.resourceList}>
                    {resources.linkedResources.map(resource => <li key={resource.id}>
                        <Badge tone="neutral">{t(`kinds.${resource.kind}` as 'kinds.GOOGLE_GROUP')}</Badge>
                        {resource.kind === 'DRIVE_FOLDER'
                            ? <a href={resource.address} target="_blank" rel="noopener noreferrer">{resource.label || resource.address}</a>
                            : <span>{resource.label ? `${resource.label}: ` : ''}{resource.address}</span>}
                        {canManage && <Button variant="outline"
                                              disabled={pending}
                                              ariaLabel={t('removeFor', {name: resource.label || resource.address})}
                                              onClick={() => remove(resource.id)}>{t('remove')}</Button>}
                    </li>)}
                </ul>}
            {error && <ErrorStatus error={error}/>}
        </div>
        <div>
            <h3>{t('chat')}</h3>
            {resources.chatSpaces.length === 0
                ? <p><Muted>{t('chatNone')}</Muted></p>
                : <ul className={styles.resourceList}>
                    {resources.chatSpaces.map(space => <li key={space.id ?? space.displayName}>
                        <span># {space.displayName}</span>
                        {canManage && space.channel && space.id !== undefined &&
                            <Button variant="outline"
                                    disabled={pending}
                                    ariaLabel={t('unlinkChatFor', {name: space.displayName})}
                                    onClick={() => unlink(space.id as number)}>{t('unlinkChat')}</Button>}
                    </li>)}
                </ul>}
            {canManage && <ActionForm action={fd => addChatChannelAction(bodyId, fd)}
                                      submitLabel={t('linkChat')}
                                      successMessage={t('chatLinked')}
                                      resetOnSuccess
                                      ariaLabel={t('linkChat')}>
                <TextField name="space" label={t('chatSpace')} required maxLength={300}
                           placeholder="https://chat.google.com/room/…"/>
            </ActionForm>}
        </div>
        {canManage && <div>
                <h3>{t('addTitle')}</h3>
                <ActionForm action={fd => addLinkedResourceAction(bodyId, fd)}
                            submitLabel={t('addTitle')}
                            successMessage={t('added')}
                            resetOnSuccess
                            ariaLabel={t('addTitle')}>
                    <SelectField name="kind"
                                 label={t('kind')}
                                 required
                                 defaultValue="SHARED_MAILBOX"
                                 options={linkedResourceKinds.map(kind => ({
                                     value: kind,
                                     label: t(`kinds.${kind}` as 'kinds.GOOGLE_GROUP'),
                                 }))}/>
                    <TextField name="address" label={t('address')} required maxLength={300}/>
                    <TextField name="label" label={t('label')} maxLength={120}/>
                </ActionForm>
            </div>}
    </div>;
}
