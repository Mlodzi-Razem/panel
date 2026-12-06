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
import { PlusIcon } from "@phosphor-icons/react/ssr";
import ElectionsTable from "@/components/elections/ElectionsTable";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import { LinkButton, Page } from "@/components/page/Page";
import { listElections } from "@/panel-api/elections/elections";
import { ELECTIONS_PERMISSIONS } from "@/panel-api/elections/types";
import { hasPermission } from "@/panel-api/members/me";
import { requireMe } from "@/panel-api/members/requireMe";

export default async function ElectionsPage() {
    const me = await requireMe();
    if (!me) {
        return null;
    }

    const t = await getTranslations("elections");
    const result = await listElections();
    const canCreate = hasPermission(me, ELECTIONS_PERMISSIONS.manage);

    return <Page title={t("title")}
                 actions={canCreate && <LinkButton href="/wybory/nowe" primary>
                     <PlusIcon aria-hidden/>{t("newElection")}
                 </LinkButton>}>
        {result.ok
            ? <ElectionsTable elections={result.data}/>
            : <ApiErrorNotice error={result.error}/>}
    </Page>;
}
