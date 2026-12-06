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
import {
    EditElectionForm,
    FreezeRollForm,
    ParametersForm,
    QuestionsForm,
    ScheduleForm,
    TransitionForm,
} from "@/components/elections/kkw/forms";
import type { BodyOption, MemberTypeOption } from "@/components/elections/kkw/forms";
import type { ElectionTabProps } from "@/components/elections/tabProps";
import { FormattedDate } from "@/components/members/format";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import { Badge, Card, DescriptionList, Muted, Notice } from "@/components/page/Page";
import { getParity, listElectionEvents } from "@/panel-api/elections/elections";
import { MANUAL_TARGET_STATES, NEXT_STATES } from "@/panel-api/elections/types";
import type { ElectionSchedule } from "@/panel-api/elections/types";
import { getBody, listBodies } from "@/panel-api/members/bodies";

const SCHEDULE_FIELDS = [
    'nominationsOpenAt', 'nominationsCloseAt', 'verificationDeadlineAt',
    'votingOpenAt', 'votingCloseAt', 'resultsAnnouncementAt',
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
        ? bodiesResult.data.map(b => ({id: b.id, name: b.name})).sort((a, b) => a.name.localeCompare(b.name))
        : [];
    const bodyName = (id: number | null | undefined) =>
        id == null ? null : bodies.find(b => b.id === id)?.name ?? `#${id}`;

    const editable = access.canManage && election.state !== 'CANCELLED' && election.state !== 'RESULT_PUBLISHED';
    const targets = NEXT_STATES[election.state].filter(s => MANUAL_TARGET_STATES.some(m => m === s));
    const parameters = election.parameters;

    const memberTypes: Record<string, MemberTypeOption[]> = {};
    if (editable) {
        const ids = new Set<number>();
        if (parameters) {
            ids.add(parameters.targetBodyId);
        }
        detail.questions.forEach(q => q.bodyId != null && ids.add(q.bodyId));
        const details = await Promise.all([...ids].map(async id => ({id, result: await getBody(id)})));
        for (const {id, result} of details) {
            if (result.ok) {
                memberTypes[String(id)] = result.data.memberTypes
                    .filter(type => !type.archived)
                    .map(type => ({id: type.id, name: type.name}));
            }
        }
    }

    const parity = parameters && access.commission ? await getParity(election.id) : null;
    const notSet = t("kkw.facts.notSet");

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
                <Fact label={t("kkw.facts.createdAt")}><FormattedDate value={election.createdAt}/></Fact>
            </DescriptionList>
            {access.canManage && election.state === 'DRAFT' && bodiesResult.ok &&
                <EditElectionForm election={election} bodies={bodies}/>}
        </Card>

        <Card title={t("kkw.sections.schedule")}>
            {editable
                ? <ScheduleForm electionId={election.id} schedule={election.schedule}/>
                : <DescriptionList>
                    {SCHEDULE_FIELDS.map(field => <Fact key={field} label={t(`kkw.schedule.${field}`)}>
                        {election.schedule[field] ? <FormattedDate value={election.schedule[field]}/> : notSet}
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
                <Fact label={t("kkw.parameters.tieRule")}>{t(`kkw.parameters.tieRules.${parameters.tieRule}`)}</Fact>
                <Fact label={t("kkw.parameters.minTurnoutPercent")}>
                    {parameters.minTurnoutPercent ?? notSet}
                </Fact>
            </DescriptionList>}
            {!parameters && !editable && <Muted>{notSet}</Muted>}
            {editable && bodiesResult.ok && <ParametersForm election={election} bodies={bodies}/>}
        </Card>

        <Card title={t("kkw.sections.questions")}>
            {!editable && detail.questions.length === 0 && <Muted>{notSet}</Muted>}
            {!editable && detail.questions.length > 0 && <DescriptionList>
                {detail.questions.map(q => <Fact key={q.id} label={`${q.ordinal}. ${q.title}`}>
                    {[q.bodyName, `${t("kkw.questions.seats")}: ${q.seats}`,
                        `${q.minChoices}-${q.maxChoices}`].filter(Boolean).join(", ")}
                </Fact>)}
            </DescriptionList>}
            {editable && bodiesResult.ok &&
                <QuestionsForm electionId={election.id}
                               questions={detail.questions}
                               bodies={bodies}
                               memberTypes={memberTypes}
                               defaultBodyId={parameters?.targetBodyId ?? null}/>}
        </Card>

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

    return <Card title={t("kkw.sections.roll")}>
        {roll
            ? <DescriptionList>
                <Fact label={t("kkw.roll.policy")}>{roll.policyCode}</Fact>
                <Fact label={t("kkw.roll.entries")}>{roll.entriesCount}</Fact>
                <Fact label={t("kkw.roll.frozenAt")}><FormattedDate value={roll.frozenAt}/></Fact>
                <Fact label={t("fields.decisionReference")}>{roll.decisionReference}</Fact>
            </DescriptionList>
            : <Muted>{t("kkw.roll.none")}</Muted>}
        {!roll && access.canManage && <FreezeRollForm electionId={election.id}/>}
    </Card>;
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
            {events.length > 0 && <ol>
                {events.map(event => <li key={event.id}>
                    <strong>
                        {t.has(`kkw.eventTypes.${event.type}`) ? t(`kkw.eventTypes.${event.type}`) : event.type}
                    </strong>
                    {' '}<Muted><FormattedDate value={event.createdAt}/></Muted>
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
