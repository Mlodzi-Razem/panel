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
import { savePreferencesAction } from "@/app/actions/notifications";
import ActionForm from "@/components/form/ActionForm";
import type { NotificationPreferences } from "@/panel-api/notifications/notifications";
import styles from "./Notifications.module.scss";

const CHANNEL_ORDER = ['PANEL', 'CHAT', 'EMAIL'] as const;

/** The matrix category x channel. The panel channel of a mandatory category is fixed (on). */
export default function PreferencesForm({preferences}: { preferences: NotificationPreferences }) {
    const t = useTranslations('notifications');

    return <ActionForm action={savePreferencesAction} submitLabel={t('save')} successMessage={t('saved')}
                       ariaLabel={t('preferencesTitle')}>
        <table className={styles.matrix}>
            <thead>
            <tr>
                <th scope="col">{t('category')}</th>
                {CHANNEL_ORDER.map(channel => <th scope="col" key={channel}>
                    {t(`channel.${channel}`)}
                    {preferences.channels[channel] === false && <span className={styles.fixed}> ({t('channelOff')})</span>}
                </th>)}
            </tr>
            </thead>
            <tbody>
            {preferences.categories.map(row => <tr key={row.category}>
                <th scope="row">
                    {row.label}
                    {row.mandatory && <span className={styles.fixed}> ({t('mandatory')})</span>}
                </th>
                {CHANNEL_ORDER.map(channel => {
                    const mode = row.modes[channel] ?? 'OFF';
                    const fixed = channel === 'PANEL' && row.mandatory;
                    const name = `${row.category}:${channel}`;
                    if (fixed) {
                        return <td key={channel}><span className={styles.fixed}>{t('mode.INSTANT')}</span>
                            <input type="hidden" name={name} value="INSTANT"/></td>;
                    }
                    const modes = channel === 'EMAIL' ? ['OFF', 'INSTANT', 'DIGEST'] : ['OFF', 'INSTANT'];
                    return <td key={channel}>
                        <select name={name} defaultValue={mode} aria-label={`${row.label}: ${t(`channel.${channel}`)}`}>
                            {modes.map(m => <option key={m} value={m}>{t(`mode.${m}`)}</option>)}
                        </select>
                    </td>;
                })}
            </tr>)}
            </tbody>
        </table>
    </ActionForm>;
}
