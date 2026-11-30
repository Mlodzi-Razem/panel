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
import { forbidden } from "@/components/fees/guard";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import NewKindWizard from "@/components/organs/NewKindWizard";
import { Card, Page } from "@/components/page/Page";
import { hasPermission } from "@/panel-api/members/me";
import { requireMe } from "@/panel-api/members/requireMe";
import { PERMISSIONS } from "@/panel-api/members/types";
import { listKinds } from "@/panel-api/organs/organs";

export default async function NewOrganKindPage() {
    const me = await requireMe();
    if (!me) {
        return null;
    }
    const t = await getTranslations('organs');
    if (!hasPermission(me, PERMISSIONS.organsAdmin)) {
        return forbidden(t('wizard.title'));
    }

    const kinds = await listKinds();

    return <Page title={t('wizard.title')} subtitle={t('wizard.subtitle')} backHref="/ustawienia/organy"
                 backLabel={t('backToList')}>
        {kinds.ok
            ? <Card><NewKindWizard kinds={kinds.data}/></Card>
            : <ApiErrorNotice error={kinds.error}/>}
    </Page>;
}
