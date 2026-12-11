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
import TrusteeKeyForm from "./TrusteeKeyForm";
import {requireMe} from "@/panel-api/members/requireMe";
import {getKeyConfirmations} from "@/panel-api/elections/elections";
import { getTranslations } from "next-intl/server";
import BeleniosActions from "@/components/elections/trustees/BeleniosActions";
import { ApprovalDialog, TieForm } from "@/components/elections/trustees/ResultForms";
import TrusteesForm from "@/components/elections/trustees/TrusteesForm";
import type { CommissionMember } from "@/components/elections/trustees/TrusteesForm";
import type { ElectionTabProps } from "@/components/elections/tabProps";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import { FormattedDate } from "@/components/members/format";
import { Badge, Card, DescriptionList, DownloadButton, ExternalButton, Muted, TableWrap } from "@/components/page/Page";
import type { Tone } from "@/components/page/Page";
import { getBeleniosParticipation, getElectionResult, getBeleniosTurnout } from "@/panel-api/elections/elections";
import type { ElectionResult, ResultStatus } from "@/panel-api/elections/types";
import { getBody } from "@/panel-api/members/bodies";

const BELENIOS_STEPS = [
    'BELENIOS_DRAFT_CREATED', 'BELENIOS_QUESTIONS_SET', 'BELENIOS_VOTERS_SET',
    'BELENIOS_CREDENTIALS_GENERATED', 'BELENIOS_TRUSTEES_SET', 'BELENIOS_DATES_SET', 'CREDENTIALS_SECRECY_VERIFIED', 'BELENIOS_VALIDATED',
] as const;

const STATUS_TONE: Record<ResultStatus, Tone> = {TIE_PENDING: 'warning', COMPUTED: 'info', APPROVED: 'success'};

async function TrusteesCard({election, access, detail, trusteesReady}: ElectionTabProps & {trusteesReady: boolean}) {
    const t = await getTranslations("elections.trustees");
    const editable = access.canManage
        && ['DRAFT', 'NOMINATIONS_OPEN', 'VERIFICATION'].includes(election.state);

    const [me, confirmations]=await Promise.all([requireMe(),access.commission?getKeyConfirmations(election.id):Promise.resolve(null)]);
    const confirmed=confirmations?.ok?confirmations.data:[];
    const ownTrustee=detail.trustees.find(x=>x.memberId===me?.member.id && x.role==='TRUSTEE');
    const canConfirm=trusteesReady && ownTrustee && election.state==='READY' && detail.setupSteps.includes('BELENIOS_TRUSTEES_SET') && !detail.setupSteps.includes('BELENIOS_VALIDATED') && confirmations?.ok && !confirmed.some(c=>c.memberId===ownTrustee.memberId);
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
                            <th scope="col">Potwierdzenie klucza</th>
                        </tr>
                    </thead>
                    <tbody>
                        {detail.trustees.map(x => <tr key={`${x.role}-${x.memberId}`}>
                            <td>{x.memberName}</td>
                            <td>{t(`trustees.roles.${x.role}`)}</td>
                            <td>{x.role!=='TRUSTEE'?'Nie dotyczy':confirmed.find(c=>c.memberId===x.memberId)?<Badge tone="success">Potwierdzono</Badge>:<Badge tone="muted">{detail.setupSteps.includes('BELENIOS_VALIDATED')?'Brak zapisu (wcześniejsze wybory)':'Oczekuje'}</Badge>}</td>
                        </tr>)}
                    </tbody>
                </TableWrap>
            </>}
        {confirmations && !confirmations.ok && <ApiErrorNotice error={confirmations.error}/>}
        {canConfirm && <TrusteeKeyForm id={election.id}/>}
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

    const showParticipation = hasVoting && (state === 'READY' || state === 'VOTING_CLOSED')
        && (access.commission || access.participant);

    const [turnout, result, participation] = await Promise.all([
        showTurnout ? getBeleniosTurnout(election.id) : Promise.resolve(null),
        showResult ? getElectionResult(election.id) : Promise.resolve(null),
        showParticipation ? getBeleniosParticipation(election.id) : Promise.resolve(null),
    ]);
    const progress = participation?.ok ? participation.data.progress : null;
    const tasks = participation?.ok ? participation.data.tasks : [];

    const done = new Set(detail.setupSteps);
    const waitingForTrustees = done.has('BELENIOS_TRUSTEES_SET') && !done.has('BELENIOS_VALIDATED');
    const showBelenios = access.commission && state === 'READY' || state === 'VOTING' || state === 'VOTING_CLOSED' || done.size > 0;

    return <>
        <TrusteesCard {...props} trusteesReady={progress?.trusteesReady === true}/>
        {showBelenios && <Card title={t("belenios.title")}>
            {election.ballotMode && <DescriptionList>
                <div>
                    <dt>{t("belenios.ballotMode")}</dt><dd>{t(`belenios.ballotModes.${election.ballotMode}`)}</dd>
                </div>
            </DescriptionList>}
            {waitingForTrustees && <p role="status">Oczekiwanie na zakończenie konfiguracji kluczy przez powierników i przygotowanie poświadczeń w Beleniosie. Powiernicy wykonują procedurę w Beleniosie i zachowują klucze prywatne lokalnie. Każdy powiernik następnie potwierdza zachowanie klucza ze swojego konta MR Panelu. Po wszystkich potwierdzeniach komisja sprawdza gotowość ponownie.</p>}
            <ul>
                {BELENIOS_STEPS.map(step => <React.Fragment key={step}>
                    {step === 'BELENIOS_VALIDATED' && progress && <>
                        <li>
                            {t("belenios.progress.trustees")}{' '}
                            <Badge tone={progress.trusteesReady ? 'success' : 'warning'}>
                                {progress.trusteesReady ? t("belenios.stepDone") : t("belenios.stepPending")}
                            </Badge>
                        </li>
                        <li>
                            {t("belenios.progress.credentials")}{' '}
                            <Badge tone={progress.credentialsReady ? 'success' : 'warning'}>
                                {progress.credentialsReady ? t("belenios.stepDone") : t("belenios.stepPending")}
                            </Badge>
                        </li>
                    </>}
                    <li>
                    {t(`belenios.steps.${step}`)}{' '}
                    <Badge tone={done.has(step) ? 'success' : 'muted'}>
                        {done.has(step) ? t("belenios.stepDone") : t("belenios.stepPending")}
                    </Badge>
                    </li>
                </React.Fragment>)}
            </ul>
            {access.canManage && <BeleniosActions electionId={election.id}
                                                  canSetup={state === 'READY' && !done.has('BELENIOS_VALIDATED')}
                                                  waitingForTrustees={waitingForTrustees}
                                                  canSync={hasVoting && done.has('SETUP_VERIFIED') && (state === 'READY' || state === 'VOTING')}
                                                  canTally={hasVoting && state === 'VOTING_CLOSED'}
                                                  canFetch={hasVoting && state === 'VOTING_CLOSED'}/>}
        </Card>}
        {participation && !participation.ok && <ApiErrorNotice error={participation.error}/>}
        {tasks.length > 0 && <Card title={t("tasks.title")}>
            <TableWrap>
                <tbody>
                    {tasks.map(task => <tr key={task.kind}>
                        <td>{t(`tasks.kinds.${task.kind}`)}</td>
                        <td>
                            <Badge tone={task.done ? 'success' : 'warning'}>
                                {task.done ? t("belenios.stepDone") : t("belenios.stepPending")}
                            </Badge>
                        </td>
                        <td>{!task.done && <ExternalButton href={task.url}>{t("tasks.open")}</ExternalButton>}</td>
                    </tr>)}
                </tbody>
            </TableWrap>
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
