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
import {
    archiveBindingAction,
    archiveNationalChannelAction,
    connectBindingAction,
    connectNationalChannelAction,
    importHistoryAction,
    reconnectBindingAction,
    switchBindingToNativeAction,
    updateBindingAction,
} from "@/app/actions/community";
import ActionButton from "@/components/form/ActionButton";
import ActionForm from "@/components/form/ActionForm";
import { SelectField, TextField } from "@/components/form/Fields";
import { FormattedDate } from "@/components/members/format";
import { Badge } from "@/components/page/Page";
import { ChatBinding } from "@/panel-api/community/community";
import styles from "./Kawiarnia.module.scss";

export function ConnectForm() {
    const t = useTranslations('kawiarnia.admin');
    return <ActionForm action={connectBindingAction} submitLabel={t('connect')} successMessage={t('connected')}
                       resetOnSuccess ariaLabel={t('connectTitle')}>
        <TextField name="spaceName" label={t('spaceName')} placeholder="https://chat.google.com/room/AAAA…" maxLength={300}/>
        <TextField name="driveFolderUrl" label={t('driveFolder')} type="url" maxLength={500} placeholder="https://"/>
        <details>
            <summary>{t('advanced')}</summary>
            <SelectField name="ownerKind" label={t('ownerKind')} required defaultValue="COMMUNITY"
                         options={['COMMUNITY', 'BODY', 'DISTRICT', 'GROUP'].map(v => ({value: v, label: t(`ownerKinds.${v}`)}))}/>
            <TextField name="ownerRef" label={t('ownerRef')} required defaultValue="KAWIARNIA" maxLength={40}/>
            <SelectField name="purpose" label={t('purpose')} required defaultValue="GENERAL"
                         options={['GENERAL', 'ANNOUNCEMENTS'].map(v => ({value: v, label: t(`purposes.${v}`)}))}/>
            <SelectField name="provider" label={t('provider')} required defaultValue="GOOGLE_CHAT"
                         options={['GOOGLE_CHAT', 'PANEL_NATIVE'].map(v => ({value: v, label: t(`providers.${v}`)}))}/>
            <TextField name="membershipGroup" label={t('membershipGroup')} type="email" maxLength={200}/>
        </details>
    </ActionForm>;
}

export function BindingRow({binding, importEnabled}: { binding: ChatBinding; importEnabled: boolean }) {
    const t = useTranslations('kawiarnia.admin');
    const live = binding.state !== 'ARCHIVED';
    return <li className={styles.bindingRow}>
        <div className={styles.threadMeta}>
            <strong>{binding.ownerKind} / {binding.ownerRef} / {t(`purposes.${binding.purpose}`)}</strong>
            <Badge tone={binding.state === 'ACTIVE' ? 'success' : binding.state === 'MISSING' ? 'danger' : 'muted'}>
                {t(`states.${binding.state}`)}
            </Badge>
            <Badge tone="brand">{t(`providers.${binding.provider}`)}</Badge>
        </div>
        <dl>
            {binding.spaceName && <><dt>{t('spaceName')}</dt><dd><code>{binding.spaceName}</code>{binding.displayName && ` (${binding.displayName})`}</dd></>}
            {binding.membershipGroup && <><dt>{t('membershipGroup')}</dt><dd>{binding.membershipGroup}</dd></>}
            {binding.missingSince && <><dt>{t('missingSince')}</dt><dd><FormattedDate value={binding.missingSince}/></dd></>}
            {binding.lastSeenAt && <><dt>{t('lastSeen')}</dt><dd><FormattedDate value={binding.lastSeenAt}/></dd></>}
            {binding.lastErrorCode && <><dt>{t('lastError')}</dt><dd><code>{binding.lastErrorCode}</code></dd></>}
        </dl>
        {live && <div className={styles.bindingActions}>
            <details>
                <summary>{t('edit')}</summary>
                <ActionForm action={updateBindingAction.bind(null, binding.id)} submitLabel={t('save')}
                            successMessage={t('saved')} ariaLabel={t('edit')}>
                    <TextField name="driveFolderUrl" label={t('driveFolder')} type="url" maxLength={500}
                               defaultValue={binding.driveFolderUrl ?? ''} placeholder="https://"/>
                    <TextField name="membershipGroup" label={t('membershipGroup')} type="email" maxLength={200}
                               defaultValue={binding.membershipGroup ?? ''}/>
                </ActionForm>
            </details>
            <details>
                <summary>{t('reconnect')}</summary>
                <ActionForm action={reconnectBindingAction.bind(null, binding.id)} submitLabel={t('reconnect')}
                            successMessage={t('reconnected')} ariaLabel={t('reconnect')}>
                    <TextField name="spaceName" label={t('spaceName')} required
                               placeholder="https://chat.google.com/room/AAAA…" maxLength={300}/>
                </ActionForm>
            </details>
            {binding.provider === 'GOOGLE_CHAT' &&
                <ActionButton action={() => switchBindingToNativeAction(binding.id)} label={t('switchNative')}
                              confirmMessage={t('switchNativeConfirm')}/>}
            {binding.provider === 'GOOGLE_CHAT' && binding.state === 'ACTIVE' && importEnabled &&
                <ActionButton action={() => importHistoryAction(binding.id)} label={t('importHistory')}
                              confirmMessage={t('importHistoryConfirm')}/>}
            <ActionButton action={() => archiveBindingAction(binding.id)} label={t('archive')} variant="danger"
                          confirmMessage={t('archiveConfirm')}/>
        </div>}
    </li>;
}

export function NationalChannels({channels}: { channels: ChatBinding[] }) {
    const t = useTranslations('kawiarnia.admin');
    return <>
        {channels.length > 0 && <ul className={styles.bindingList}>
            {channels.map(channel => <li key={channel.id} className={styles.bindingRow}>
                <div className={styles.threadMeta}>
                    <strong># {channel.displayName ?? channel.spaceName}</strong>
                    <Badge tone={channel.state === 'ACTIVE' ? 'success' : 'danger'}>{t(`states.${channel.state}`)}</Badge>
                </div>
                <div className={styles.bindingActions}>
                    <ActionButton action={() => archiveNationalChannelAction(channel.id)} label={t('unlinkChannel')}
                                  confirmMessage={t('unlinkChannelConfirm')}/>
                </div>
            </li>)}
        </ul>}
        <ActionForm action={connectNationalChannelAction} submitLabel={t('linkChannel')} successMessage={t('channelLinked')}
                    resetOnSuccess ariaLabel={t('channelsTitle')}>
            <TextField name="spaceName" label={t('spaceName')} required placeholder="https://chat.google.com/room/AAAA…"
                       maxLength={300}/>
        </ActionForm>
    </>;
}
