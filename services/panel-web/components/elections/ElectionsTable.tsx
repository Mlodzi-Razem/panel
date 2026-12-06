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
import { useTranslations } from "next-intl";
import { CheckSquareOffsetIcon } from "@phosphor-icons/react/ssr";
import { electionStateTone } from "@/components/elections/format";
import { FormattedDate } from "@/components/members/format";
import { Badge, TableWrap } from "@/components/page/Page";
import { EmptyState, NameCell } from "@/components/ui/Blocks";
import type { Election } from "@/panel-api/elections/types";

export default function ElectionsTable({elections}: { elections: Election[] }) {
    const t = useTranslations("elections");

    if (elections.length === 0) {
        return <EmptyState icon={<CheckSquareOffsetIcon aria-hidden/>} title={t("empty")}/>;
    }

    return <TableWrap>
        <thead>
            <tr>
                <th scope="col">{t("columns.title")}</th>
                <th scope="col">{t("columns.kind")}</th>
                <th scope="col">{t("columns.state")}</th>
                <th scope="col">{t("columns.votingOpen")}</th>
                <th scope="col">{t("columns.votingClose")}</th>
            </tr>
        </thead>
        <tbody>
            {elections.map(election => <tr key={election.id}>
                <td>
                    <NameCell name={election.title || t("untitled")} href={`/wybory/${election.id}`}/>
                </td>
                <td>{t(`kinds.${election.kind}`)}</td>
                <td><Badge tone={electionStateTone(election.state)}>{t(`states.${election.state}`)}</Badge></td>
                <td><FormattedDate value={election.schedule.votingOpenAt}/></td>
                <td><FormattedDate value={election.schedule.votingCloseAt}/></td>
            </tr>)}
        </tbody>
    </TableWrap>;
}
