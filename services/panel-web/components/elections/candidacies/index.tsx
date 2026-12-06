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
import CandidaciesList from "@/components/elections/candidacies/CandidaciesList";
import SubmitCandidacyForm from "@/components/elections/candidacies/SubmitCandidacyForm";
import type { ElectionTabProps } from "@/components/elections/tabProps";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import { Card } from "@/components/page/Page";
import { listCandidacies } from "@/panel-api/elections/elections";

export async function CandidaciesTab({election, access, detail, memberId}: ElectionTabProps & {
    memberId: number;
}): Promise<React.ReactNode> {
    const t = await getTranslations("elections.candidacies");
    const result = await listCandidacies(election.id);
    if (!result.ok) {
        return <ApiErrorNotice error={result.error}/>;
    }

    return <>
        {election.state === 'NOMINATIONS_OPEN' &&
            <SubmitCandidacyForm electionId={election.id} questions={detail.questions} memberId={memberId}/>}
        <Card title={t("title")}>
            <CandidaciesList electionId={election.id}
                             candidacies={result.data}
                             questions={detail.questions.map(q => ({id: q.id, title: q.title}))}
                             memberId={memberId}
                             canManage={access.canManage}
                             verifying={election.state === 'VERIFICATION'}/>
        </Card>
    </>;
}
