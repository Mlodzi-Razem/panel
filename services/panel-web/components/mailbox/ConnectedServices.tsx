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
import { useLocale, useTranslations } from "next-intl";
import { requestGoogleConsent } from "@/auth/googleGrant";
import Button from "@/components/button/Button";
import { fetchGrant, revokeGrant } from "@/components/mailbox/mailClient";
import { formatFullDate } from "@/components/mailbox/format";
import { Badge, Card, Notice } from "@/components/page/Page";
import type { GrantInfo } from "@/panel-api/mailbox/types";
import styles from "./Mailbox.module.scss";

type State = { grant: GrantInfo | null; failed: boolean };

export default function ConnectedServices() {
    const t = useTranslations('connectedServices');
    const locale = useLocale();
    const [state, setState] = useState<State | null>(null);
    const [busy, setBusy] = useState(false);
    const [actionFailed, setActionFailed] = useState(false);

    useEffect(() => {
        let alive = true;
        fetchGrant()
            .then(grant => alive && setState({grant, failed: false}))
            .catch(() => alive && setState({grant: null, failed: true}));
        return () => {
            alive = false;
        };
    }, []);

    const disconnect = async () => {
        if (!window.confirm(t('disconnectConfirm'))) {
            return;
        }
        setBusy(true);
        setActionFailed(false);
        try {
            await revokeGrant();
            setState({grant: {status: 'REVOKED', scopes: [], grantedAt: null}, failed: false});
        } catch {
            setActionFailed(true);
        } finally {
            setBusy(false);
        }
    };

    const status = state?.grant?.status;
    const connected = status === 'CONNECTED';
    const reauth = status === 'REAUTH_REQUIRED';

    return <Card id="connected-services" title={t('title')}>
        {state === null && <p role="status">{t('loading')}</p>}
        {state?.failed && <Notice tone="danger" role="alert">{t('error')}</Notice>}
        {actionFailed && <Notice tone="danger" role="alert">{t('actionError')}</Notice>}
        {state?.grant && <div className={styles.serviceRow}>
            <strong>{t('google')}</strong>
            <Badge tone={connected ? 'success' : reauth ? 'warning' : 'muted'}>
                {t(`status.${status ?? 'MISSING'}`)}
            </Badge>
            {connected && state.grant.grantedAt
                && <span>{t('grantedAt', {date: formatFullDate(state.grant.grantedAt, locale)})}</span>}
            {connected
                ? <Button variant="outline" disabled={busy} onClick={() => void disconnect()}>{t('disconnect')}</Button>
                : <Button variant="primary" onClick={() => void requestGoogleConsent('/user')}>
                    {reauth ? t('reconnect') : t('connect')}
                </Button>}
        </div>}
    </Card>;
}
