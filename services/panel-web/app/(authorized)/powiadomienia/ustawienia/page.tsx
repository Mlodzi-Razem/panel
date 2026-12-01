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

import React from "react";
import { getTranslations } from "next-intl/server";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import PreferencesForm from "@/components/notifications/PreferencesForm";
import { Card, Page } from "@/components/page/Page";
import { getNotificationPreferences } from "@/panel-api/notifications/notifications";
import { requireMe } from "@/panel-api/members/requireMe";

export default async function NotificationPreferencesPage() {
    const me = await requireMe();
    if (!me) {
        return null;
    }
    const t = await getTranslations('notifications');
    const result = await getNotificationPreferences();

    if (!result.ok) {
        return <Page title={t('preferencesTitle')} backHref="/powiadomienia" backLabel={t('title')}>
            <ApiErrorNotice error={result.error}/>
        </Page>;
    }

    return <Page title={t('preferencesTitle')} subtitle={t('preferencesSubtitle')} backHref="/powiadomienia"
                 backLabel={t('title')}>
        <Card hint={t('preferencesHint')}>
            <PreferencesForm preferences={result.data}/>
        </Card>
    </Page>;
}
