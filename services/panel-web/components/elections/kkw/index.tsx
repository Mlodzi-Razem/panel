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
import electionStyles from "../Elections.module.scss";
import { getTranslations } from "next-intl/server";
import {
    EditElectionForm,
    FreezeRollForm,
    ParametersForm,
    ScheduleForm,
    TransitionForm,
} from "@/components/elections/kkw/forms";
import type { BodyOption } from "@/components/elections/kkw/forms";
import type { ElectionTabProps } from "@/components/elections/tabProps";
import { FormattedDate } from "@/components/members/format";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import { Badge, Card, DescriptionList, Muted, Notice, TableWrap } from "@/components/page/Page";
import { getParity, getRollPreview, listElectionEvents } from "@/panel-api/elections/elections";
import { MANUAL_TARGET_STATES, NEXT_STATES } from "@/panel-api/elections/types";
import type { ElectionSchedule, RollPreview } from "@/panel-api/elections/types";
import {getKkwAdmin} from "@/panel-api/elections/workflow";
import { listBodies } from "@/panel-api/members/bodies";

const SCHEDULE_FIELDS = [
    'nominationsOpenAt', 'nominationsCloseAt', 'campaignEndAt',
    'votingOpenAt', 'votingCloseAt',
] as const satisfies readonly (keyof ElectionSchedule)[];

const TIMELINE_FIELDS = ['silenceFrom', 'silenceUntil', 'resultDeadline', 'appealsUntil', 'rulingUntil'] as const;

function Fact({label, children}: { label: string; children: React.ReactNode }) {
    return <>
        <dt>{label}</dt>
        <dd>{children}</dd>
    </>;
}

export async function KkwOverviewTab({election, access, detail}: ElectionTabProps): Promise<React.ReactNode> {
    const t = await getTranslations("elections");
    const bodiesResult = await listBodies();
    const bodies: BodyOption[] = bodiesResult.ok
        ? bodiesResult.data.map(b => ({id: b.id, name: b.name, kind: b.kind, parentBodyId: b.parentBodyId})).sort((a, b) => a.name.localeCompare(b.name))
        : [];
    const bodyName = (id: number | null | undefined) =>
        id == null ? null : bodies.find(b => b.id === id)?.name ?? `#${id}`;

    const editable = access.canManage && election.state !== 'CANCELLED' && election.state !== 'RESULT_PUBLISHED';
    const targets = NEXT_STATES[election.state].filter(s => MANUAL_TARGET_STATES.some(m => m === s));
    const parameters = election.parameters;
    const districts = bodies.filter(b => b.kind === 'DISTRICT');
    const ballot = detail.questions[0];

    const parity = parameters && access.commission ? await getParity(election.id) : null;
    const notSet = t("kkw.facts.notSet");
    const workflow=access.commission?await getKkwAdmin(election.id):null;

    return <>
        {!bodiesResult.ok && <ApiErrorNotice error={bodiesResult.error}/>}

        <Card title={t("kkw.sections.details")}>
            <DescriptionList>
                <Fact label={t("kkw.facts.title")}>{election.title || t("untitled")}</Fact>
                <Fact label={t("kkw.facts.kind")}>{t(`kinds.${election.kind}`)}</Fact>
                <Fact label={t("kkw.facts.state")}>{t(`states.${election.state}`)}</Fact>
                <Fact label={t("kkw.facts.kkw")}>{bodyName(election.kkwBodyId)}</Fact>
                {election.districtBodyId != null &&
                    <Fact label={t("kkw.facts.district")}>{bodyName(election.districtBodyId)}</Fact>}
                <Fact label={t("kkw.facts.decisionReference")}>{election.decisionReference || notSet}</Fact>
                {workflow?.ok&&workflow.data.requester&&<Fact label="Osoba zgłaszająca wybory">{workflow.data.requester.name}</Fact>}
                <Fact label={t("kkw.facts.createdAt")}><FormattedDate value={election.createdAt}/></Fact>
            </DescriptionList>
            {access.canManage && election.state === 'DRAFT' && bodiesResult.ok &&
                <EditElectionForm election={election} districts={districts}/>}
        </Card>

        <Card title={t("kkw.sections.schedule")}>
            {editable
                ? <ScheduleForm election={election}/>
                : <DescriptionList>
                    {SCHEDULE_FIELDS.map(field => <Fact key={field} label={t(`kkw.schedule.${field}`)}>
                        {field==='nominationsOpenAt'&&election.schedule.nominationsOnAnnouncement&&!election.schedule[field]?'Od ogłoszenia uchwały':election.schedule[field] ? <FormattedDate value={election.schedule[field]}/> : notSet}
                    </Fact>)}
                </DescriptionList>}
        </Card>

        <Card title={t("kkw.sections.parameters")}>
            {parameters && <DescriptionList>
                <Fact label={t("kkw.parameters.targetBody")}>{bodyName(parameters.targetBodyId)}</Fact>
                <Fact label={t("kkw.parameters.seatsToFill")}>{parameters.seatsToFill}</Fact>
                <Fact label={t("kkw.parameters.seatsFull")}>{parameters.seatsFull}</Fact>
                <Fact label={t("kkw.parameters.rollDate")}><FormattedDate value={parameters.rollDate}/></Fact>
                <Fact label={t("kkw.parameters.blankVote")}>
                    {parameters.blankVote ? t("kkw.parameters.yes") : t("kkw.parameters.no")}
                </Fact>
                <Fact label={t("kkw.parameters.ballotMode")}>
                    {election.ballotMode ? t(`kkw.parameters.ballotModes.${election.ballotMode}`) : notSet}
                </Fact>
            </DescriptionList>}
            {!parameters && !editable && <Muted>{notSet}</Muted>}
            {editable && bodiesResult.ok && <ParametersForm election={election} bodies={bodies} request={workflow?.ok?workflow.data.linkedRequest:null} parity={parity?.ok?parity.data:null}/>}
        </Card>

        {ballot && <Card title={t("kkw.sections.ballot")}>
            <DescriptionList>
                <Fact label={t("kkw.ballot.body")}>{ballot.bodyName ?? ballot.title}</Fact>
                <Fact label={t("kkw.ballot.seats")}>{ballot.seats}</Fact>
                <Fact label={t("kkw.ballot.maxChoices")}>{ballot.maxChoices}</Fact>
            </DescriptionList>
        </Card>}

        {access.commission && <Card title={t("kkw.sections.parity")}>
            {!parity && <Muted>{t("kkw.parity.notAvailable")}</Muted>}
            {parity && !parity.ok && <ApiErrorNotice error={parity.error}/>}
            {parity?.ok && <>
                <Badge tone={parity.data.unreachable ? 'danger' : 'success'}>
                    {parity.data.unreachable ? t("kkw.parity.unreachable") : t("kkw.parity.ok")}
                </Badge>
                <DescriptionList>
                    <Fact label={t("kkw.parity.seatsFull")}>{parity.data.seatsFull}</Fact>
                    <Fact label={t("kkw.parity.cap")}>{parity.data.cap}</Fact>
                    <Fact label={t("kkw.parity.remainingFemale")}>{parity.data.remainingFemale}</Fact>
                    <Fact label={t("kkw.parity.remainingNonFemale")}>{parity.data.remainingNonFemale}</Fact>
                    <Fact label={t("kkw.parity.withoutDeclaration")}>
                        {parity.data.membersWithoutDeclaration.length}
                    </Fact>
                </DescriptionList>
            </>}
        </Card>}

        {access.canManage && targets.length > 0 && <Card title={t("kkw.sections.transition")}>
            <TransitionForm electionId={election.id} targets={targets}/>
        </Card>}
    </>;
}

export async function KkwRollTab({election, access, detail}: ElectionTabProps): Promise<React.ReactNode> {
    const t = await getTranslations("elections");
    const roll = detail.roll;
    const previewResult = !roll && (access.canManage || access.canRead) ? await getRollPreview(election.id) : null;

    return <>
        <Card title={t("kkw.sections.roll")}>
            {roll
                ? <DescriptionList>
                    <Fact label={t("kkw.roll.policy")}>{roll.policyCode}</Fact>
                    <Fact label={t("kkw.roll.entries")}>{roll.entriesCount}</Fact>
                    <Fact label={t("kkw.roll.frozenAt")}><FormattedDate value={roll.frozenAt}/></Fact>
                    <Fact label={t("fields.decisionReference")}>{roll.decisionReference}</Fact>
                </DescriptionList>
                : <Muted>{t("kkw.roll.none")}</Muted>}
            {!roll && access.canManage && <FreezeRollForm electionId={election.id}/>}
        </Card>
        {previewResult && <Card title={t("kkw.roll.preview.title")}>
            {previewResult.ok ? <RollPreviewView preview={previewResult.data}/> : <ApiErrorNotice error={previewResult.error}/>}
        </Card>}
    </>;
}

async function RollPreviewView({preview}: { preview: RollPreview }): Promise<React.ReactNode> {
    const t = await getTranslations("elections");
    const voters = (rows: RollPreview["eligible"]) => <TableWrap>
        <thead>
            <tr>
                <th scope="col">{t("kkw.roll.preview.number")}</th>
                <th scope="col">{t("kkw.roll.preview.name")}</th>
            </tr>
        </thead>
        <tbody>
            {rows.map(row => <tr key={row.memberId}>
                <td>{row.memberNumber}</td>
                <td>{row.name}</td>
            </tr>)}
        </tbody>
    </TableWrap>;

    return <>
        <DescriptionList>
            <Fact label={t("kkw.roll.preview.asOf")}>
                <FormattedDate value={preview.asOf}/>
                {preview.rollDateInFuture && <> <Badge tone="warning">{t("kkw.roll.preview.today")}</Badge></>}
            </Fact>
            <Fact label={t("kkw.roll.preview.eligible")}>{preview.eligibleCount}</Fact>
            <Fact label={t("kkw.roll.preview.excluded")}>{preview.excludedCount}</Fact>
            <Fact label={t("kkw.roll.preview.missingAddress")}>
                <Badge tone={preview.missingAddress.length > 0 ? "danger" : "success"}>
                    {preview.missingAddress.length}
                </Badge>
            </Fact>
        </DescriptionList>
        {preview.missingAddress.length > 0 && <details open>
            <summary>
                <Badge tone="danger">{t("kkw.roll.preview.missingAddress")}</Badge> {preview.missingAddress.length}
            </summary>
            {voters(preview.missingAddress)}
        </details>}
        {preview.excluded.length > 0 && <details>
            <summary>{t("kkw.roll.preview.excluded")} {preview.excluded.length}</summary>
            <TableWrap>
                <thead>
                    <tr>
                        <th scope="col">{t("kkw.roll.preview.number")}</th>
                        <th scope="col">{t("kkw.roll.preview.name")}</th>
                        <th scope="col">{t("kkw.roll.preview.reasons")}</th>
                    </tr>
                </thead>
                <tbody>
                    {preview.excluded.map(row => <tr key={row.memberId}>
                        <td>{row.memberNumber}</td>
                        <td>{row.name}</td>
                        <td>{row.reasons.map(reason => t(`kkw.roll.preview.reason.${reason}`)).join(", ")}</td>
                    </tr>)}
                </tbody>
            </TableWrap>
        </details>}
        {preview.eligible.length > 0 && <details>
            <summary>{t("kkw.roll.preview.eligible")} {preview.eligible.length}</summary>
            {voters(preview.eligible)}
        </details>}
    </>;
}

export async function KkwTimelineTab({election, detail}: ElectionTabProps): Promise<React.ReactNode> {
    const t = await getTranslations("elections");
    const tf = await getTranslations("fields");
    const result = await listElectionEvents(election.id);
    const timeline = detail.timeline;
    const events = result.ok
        ? [...result.data].sort((a, b) => b.createdAt.localeCompare(a.createdAt) || b.id - a.id)
        : [];

    return <>
        <Card title={t("kkw.sections.derived")}>
            <DescriptionList>
                {TIMELINE_FIELDS.map(field => <Fact key={field} label={t(`kkw.derived.${field}`)}>
                    {timeline[field] ? <FormattedDate value={timeline[field]}/> : t("kkw.facts.notSet")}
                </Fact>)}
            </DescriptionList>
        </Card>

        <Card title={t("kkw.sections.events")}>
            {!result.ok && <ApiErrorNotice error={result.error}/>}
            {result.ok && events.length === 0 && <Muted>{t("kkw.events.empty")}</Muted>}
            {events.length > 0 && <ol className={electionStyles.historyList}>
                {events.map(event => <li key={event.id} className={electionStyles.historyItem}>
                    <div className={electionStyles.historyHead}><strong>
                        {t.has(`kkw.eventTypes.${event.type}`) ? t(`kkw.eventTypes.${event.type}`) : event.type}
                    </strong>
                    <Muted><FormattedDate value={event.createdAt}/></Muted></div>
                    {event.actorName && <div>{event.actorName}</div>}
                    {event.decisionReference && <div>
                        {t("fields.decisionReference")}: {event.decisionReference}
                    </div>}
                    {event.reason && <div>{t("fields.reason")}: {event.reason}</div>}
                    {event.fields.length > 0 && <div>
                        {t("kkw.events.fields")}: {event.fields.map(f => tf.has(f) ? tf(f) : f).join(", ")}
                    </div>}
                </li>)}
            </ol>}
        </Card>
        {election.state === 'CANCELLED' && <Notice tone="danger">{t("states.CANCELLED")}</Notice>}
    </>;
}
