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
import BeleniosActions from "@/components/elections/trustees/BeleniosActions";
import { ApprovalDialog, TieForm } from "@/components/elections/trustees/ResultForms";
import TrusteesForm from "@/components/elections/trustees/TrusteesForm";
import type { CommissionMember } from "@/components/elections/trustees/TrusteesForm";
import type { ElectionTabProps } from "@/components/elections/tabProps";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import { FormattedDate } from "@/components/members/format";
import { Badge, Card, DescriptionList, DownloadButton, Muted, TableWrap } from "@/components/page/Page";
import type { Tone } from "@/components/page/Page";
import { getElectionResult, getBeleniosTurnout } from "@/panel-api/elections/elections";
import type { ElectionResult, ResultStatus } from "@/panel-api/elections/types";
import { getBody } from "@/panel-api/members/bodies";

const BELENIOS_STEPS = [
    'BELENIOS_DRAFT_CREATED', 'BELENIOS_QUESTIONS_SET', 'BELENIOS_VOTERS_SET',
    'BELENIOS_TRUSTEES_SET', 'BELENIOS_DATES_SET', 'BELENIOS_VALIDATED',
] as const;

const STATUS_TONE: Record<ResultStatus, Tone> = {TIE_PENDING: 'warning', COMPUTED: 'info', APPROVED: 'success'};

async function TrusteesCard({election, access, detail}: ElectionTabProps) {
    const t = await getTranslations("elections.trustees");
    const editable = access.canManage
        && ['DRAFT', 'NOMINATIONS_OPEN', 'VERIFICATION'].includes(election.state);

    let members: CommissionMember[] = [];
    let bodyError: React.ReactNode = null;
    if (editable) {
        const body = await getBody(election.kkwBodyId);
        if (body.ok) {
            const selected = new Set(detail.trustees.filter(x => x.role === 'TRUSTEE').map(x => x.memberId));
            const seen = new Set<number>();
            members = body.data.composition.flatMap(entry => {
                if (seen.has(entry.memberId)) {
                    return [];
                }
                seen.add(entry.memberId);
                return [{
                    memberId: entry.memberId,
                    name: entry.memberName,
                    chair: entry.memberTypeCode === 'CHAIR',
                    selected: selected.has(entry.memberId),
                }];
            });
        } else {
            bodyError = <ApiErrorNotice error={body.error}/>;
        }
    }

    return <Card title={t("trustees.title")}>
        {detail.trustees.length === 0
            ? <Muted>{t("trustees.empty")}</Muted>
            : <>
                <DescriptionList>
                    <div><dt>{t("trustees.threshold")}</dt><dd>{election.trusteeThreshold}</dd></div>
                </DescriptionList>
                <TableWrap>
                    <thead>
                        <tr>
                            <th scope="col">{t("trustees.columns.name")}</th>
                            <th scope="col">{t("trustees.columns.role")}</th>
                        </tr>
                    </thead>
                    <tbody>
                        {detail.trustees.map(x => <tr key={`${x.role}-${x.memberId}`}>
                            <td>{x.memberName}</td>
                            <td>{t(`trustees.roles.${x.role}`)}</td>
                        </tr>)}
                    </tbody>
                </TableWrap>
            </>}
        {bodyError}
        {editable && members.length > 0 && <TrusteesForm electionId={election.id} members={members}/>}
    </Card>;
}

async function ResultCard({election, access, result}: {
    election: ElectionTabProps['election'];
    access: ElectionTabProps['access'];
    result: ElectionResult | null;
}) {
    const t = await getTranslations("elections.trustees");

    if (!result) {
        return <Card title={t("result.title")}><Muted>{t("result.none")}</Muted></Card>;
    }

    const names = new Map(result.entries.map(entry => [entry.candidacyId, entry.candidateName]));
    const tied = result.tied.map(id => ({id, name: names.get(id) ?? String(id)}));
    const closed = election.state === 'VOTING_CLOSED';
    const acceptance = result.ballotMode === 'ACCEPTANCE';

    return <Card title={t("result.title")}
                 actions={<Badge tone={STATUS_TONE[result.status]}>{t(`result.status.${result.status}`)}</Badge>}>
        <DescriptionList>
            {result.ballotMode && <div>
                <dt>{t("result.ballotMode")}</dt><dd>{t(`result.ballotModes.${result.ballotMode}`)}</dd>
            </div>}
            <div><dt>{t("result.seats")}</dt><dd>{result.seatsToFill}</dd></div>
            <div><dt>{t("result.unfilled")}</dt><dd>{result.unfilled}</dd></div>
            {result.blankVotes != null && <div><dt>{t("result.blankVotes")}</dt><dd>{result.blankVotes}</dd></div>}
            {result.votedCount != null && <div><dt>{t("result.voted")}</dt><dd>{result.votedCount}</dd></div>}
            {result.rollSize != null && <div><dt>{t("result.rollSize")}</dt><dd>{result.rollSize}</dd></div>}
            <div>
                <dt>{t("result.quorum")}</dt>
                <dd>
                    <Badge tone={result.quorumMet ? 'success' : 'danger'}>
                        {result.quorumMet ? t("result.quorumMet") : t("result.quorumNotMet")}
                    </Badge>
                </dd>
            </div>
            {result.approvedAt && <div>
                <dt>{t("result.approvedAt")}</dt><dd><FormattedDate value={result.approvedAt}/></dd>
            </div>}
            {result.approvalDecisionReference && <div>
                <dt>{t("result.approvalReference")}</dt><dd>{result.approvalDecisionReference}</dd>
            </div>}
            {result.termStart && <div>
                <dt>{t("result.termStart")}</dt><dd><FormattedDate value={result.termStart}/></dd>
            </div>}
        </DescriptionList>
        {result.entries.length > 0 && <TableWrap>
            <thead>
                <tr>
                    <th scope="col">{t("result.columns.name")}</th>
                    {acceptance
                        ? <>
                            <th scope="col">{t("result.columns.votesFor")}</th>
                            <th scope="col">{t("result.columns.votesAgainst")}</th>
                            <th scope="col">{t("result.columns.votesAbstain")}</th>
                        </>
                        : <th scope="col">{t("result.columns.votes")}</th>}
                    <th scope="col">{t("result.columns.group")}</th>
                    <th scope="col">{t("result.columns.outcome")}</th>
                </tr>
            </thead>
            <tbody>
                {result.entries.map(entry => <tr key={entry.candidacyId}>
                    <td>{entry.candidateName}</td>
                    {acceptance
                        ? <>
                            <td>{entry.votesFor ?? 0}</td>
                            <td>{entry.votesAgainst ?? 0}</td>
                            <td>{entry.votesAbstain ?? 0}</td>
                        </>
                        : <td>{entry.votes}</td>}
                    <td>{t(`result.groups.${entry.group}`)}</td>
                    <td>
                        <Badge tone={entry.outcome === 'ELECTED' ? 'success' : 'muted'}>
                            {t(`result.outcome.${entry.outcome}`)}
                        </Badge>
                    </td>
                </tr>)}
            </tbody>
        </TableWrap>}
        {access.canManage && closed && result.status === 'TIE_PENDING' && tied.length > 1 && <>
            <h3>{t("tie.title")}</h3>
            <TieForm electionId={election.id} tied={tied}/>
        </>}
        {access.canManage && closed && result.status === 'COMPUTED'
            && <ApprovalDialog electionId={election.id} disabled={!result.quorumMet}/>}
        {(access.commission || result.status === 'APPROVED') && <p>
            <DownloadButton href={`/api/wybory/${election.id}/protokol`}>{t("result.protocol")}</DownloadButton>
        </p>}
    </Card>;
}

export async function TrusteesTab(props: ElectionTabProps): Promise<React.ReactNode> {
    const {election, access, detail} = props;
    const t = await getTranslations("elections.trustees");
    const state = election.state;
    const hasVoting = election.beleniosUuid != null;
    const showTurnout = hasVoting && (state === 'VOTING' || state === 'VOTING_CLOSED' || state === 'RESULT_PUBLISHED');
    const showResult = state === 'VOTING_CLOSED' || state === 'RESULT_PUBLISHED';

    const [turnout, result] = await Promise.all([
        showTurnout ? getBeleniosTurnout(election.id) : Promise.resolve(null),
        showResult ? getElectionResult(election.id) : Promise.resolve(null),
    ]);

    const done = new Set(detail.setupSteps);
    const showBelenios = access.commission && state === 'READY' || state === 'VOTING' || state === 'VOTING_CLOSED' || done.size > 0;

    return <>
        <TrusteesCard {...props}/>
        {showBelenios && <Card title={t("belenios.title")}>
            {election.ballotMode && <DescriptionList>
                <div>
                    <dt>{t("belenios.ballotMode")}</dt><dd>{t(`belenios.ballotModes.${election.ballotMode}`)}</dd>
                </div>
            </DescriptionList>}
            <ul>
                {BELENIOS_STEPS.map(step => <li key={step}>
                    {t(`belenios.steps.${step}`)}{' '}
                    <Badge tone={done.has(step) ? 'success' : 'muted'}>
                        {done.has(step) ? t("belenios.stepDone") : t("belenios.stepPending")}
                    </Badge>
                </li>)}
            </ul>
            {access.canManage && <BeleniosActions electionId={election.id}
                                                  canSetup={state === 'READY' && !done.has('BELENIOS_VALIDATED')}
                                                  canSync={hasVoting && (state === 'READY' || state === 'VOTING')}
                                                  canTally={hasVoting && state === 'VOTING_CLOSED'}
                                                  canFetch={hasVoting && state === 'VOTING_CLOSED'}/>}
        </Card>}
        {turnout && (turnout.ok
            ? <Card title={t("turnout.title")}>
                <DescriptionList>
                    <div><dt>{t("turnout.voted")}</dt><dd>{turnout.data.voted}</dd></div>
                    <div><dt>{t("turnout.rollSize")}</dt><dd>{turnout.data.rollSize}</dd></div>
                    <div>
                        <dt>{t("turnout.percent")}</dt>
                        <dd>{turnout.data.rollSize > 0
                            ? `${(turnout.data.voted * 100 / turnout.data.rollSize).toFixed(1)}%`
                            : '—'}</dd>
                    </div>
                </DescriptionList>
            </Card>
            : <ApiErrorNotice error={turnout.error}/>)}
        {showResult && (result && !result.ok
            ? <ApiErrorNotice error={result.error}/>
            : <ResultCard election={election} access={access} result={result?.ok ? result.data : null}/>)}
    </>;
}
