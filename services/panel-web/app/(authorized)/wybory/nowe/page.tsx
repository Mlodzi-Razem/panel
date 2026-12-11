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
import {notFound} from "next/navigation";
import {getKkwAccess} from "@/panel-api/elections/workflow";
import { getTranslations } from "next-intl/server";
import { CreateElectionForm } from "@/components/elections/kkw/forms";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import { Card, Page } from "@/components/page/Page";
import { listBodies } from "@/panel-api/members/bodies";
import { requireMe } from "@/panel-api/members/requireMe";

export default async function NewElectionPage() {
    const me = await requireMe();
    if (!me) {
        return null;
    }

    const access=await getKkwAccess();
    if(!access.ok||!access.data.manage)notFound();
    const t = await getTranslations("elections");
    const result = await listBodies();
    const options = (kind: string) => result.ok
        ? result.data.filter(b => b.kind === kind)
            .map(b => ({id: b.id, name: b.name}))
            .sort((a, b) => a.name.localeCompare(b.name))
        : [];

    return <Page title={t("kkw.create.title")} backHref="/wybory" backLabel={t("title")}>
        {!result.ok && <ApiErrorNotice error={result.error}/>}
        <Card>
            <CreateElectionForm districts={options('DISTRICT')} commissions={options('ELECTORAL_COMMISSION')}/>
        </Card>
    </Page>;
}
