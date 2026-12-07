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

import React, { useState } from "react";
import { useFormatter, useTranslations } from "next-intl";
import { resendWorkspaceInvitationAction } from "@/app/actions/accounts";
import ActionButton from "@/components/form/ActionButton";
import { Card } from "@/components/page/Page";
import type { WorkspaceAccount } from "@/panel-api/accounts/workspaceAccount";

export default function WorkspaceAccountCard({memberId, account}: { memberId: number; account: WorkspaceAccount }) {
    const t = useTranslations('accounts.member');
    const format = useFormatter();
    const [expiresAt, setExpiresAt] = useState(account.invitationExpiresAt ?? null);
    const [resent, setResent] = useState(false);
    const canResend = account.state === 'CREATED';

    return <Card id="member-workspace-account" title={t('title')}
                 actions={canResend && <ActionButton label={t('resend')}
                                                     action={() => resendWorkspaceInvitationAction(memberId)}
                                                     onSuccess={result => {
                                                         setResent(true);
                                                         setExpiresAt(result.data?.expiresAt ?? null);
                                                     }}/>}>
        <p>
            {account.address && <code>{account.address}</code>}{account.address && ' · '}
            {t(`state.${account.state}`)}
        </p>
        {canResend && expiresAt && <p>{t('expires', {date: format.dateTime(new Date(expiresAt), {dateStyle: 'medium', timeStyle: 'short'})})}</p>}
        {resent && <p role="status">{t('resent')}</p>}
    </Card>;
}
