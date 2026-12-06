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

"use client";

import React, { useEffect, useId, useRef, useState } from "react";
import { useTranslations } from "next-intl";
import ActionForm from "@/components/form/ActionForm";
import { CheckboxField, SelectField, TextField } from "@/components/form/Fields";
import styles from "@/components/form/Form.module.scss";
import {
    createElectionAction,
    freezeRollAction,
    putParametersAction,
    putScheduleAction,
    transitionElectionAction,
    updateElectionAction,
} from "@/app/actions/elections";
import type {
    Election,
    ElectionKind,
    ElectionSchedule,
    ElectionState,
} from "@/panel-api/elections/types";
import { ELECTION_KINDS, TIE_RULES } from "@/panel-api/elections/types";

export type BodyOption = { id: number; name: string; kind?: string | null; parentBodyId?: number | null };

const NATIONAL_ELECTED_KINDS = ['NATIONAL_BOARD', 'PEER_COURT', 'AUDIT_COMMISSION', 'ELECTORAL_COMMISSION'];

export function electableBodies(bodies: readonly BodyOption[], districtBodyId: number | null | undefined) {
    return bodies.filter(b => districtBodyId == null
        ? b.kind != null && NATIONAL_ELECTED_KINDS.includes(b.kind)
        : b.kind === 'DISTRICT_BOARD' && b.parentBodyId === districtBodyId);
}

function text(data: FormData, name: string): string | undefined {
    const value = data.get(name);
    return typeof value === 'string' && value.trim() !== '' ? value.trim() : undefined;
}

function integer(data: FormData, name: string): number | undefined {
    const value = text(data, name);
    return value === undefined ? undefined : Number(value);
}

function instant(data: FormData, name: string): string | null {
    const value = text(data, name);
    if (value === undefined) {
        return null;
    }
    const date = new Date(value);
    return Number.isNaN(date.getTime()) ? null : date.toISOString();
}

function toLocalInput(iso: string | null | undefined): string {
    if (!iso) {
        return '';
    }
    const date = new Date(iso);
    if (Number.isNaN(date.getTime())) {
        return '';
    }
    const pad = (n: number) => String(n).padStart(2, '0');
    return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
        + `T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}

function bodyOptions(bodies: readonly BodyOption[]) {
    return bodies.map(b => ({value: String(b.id), label: b.name}));
}

function DateTimeField({name, label, value}: { name: string; label: string; value: string | null | undefined }) {
    const id = useId();
    const ref = useRef<HTMLInputElement>(null);
    useEffect(() => {
        if (ref.current) {
            ref.current.value = toLocalInput(value);
        }
    }, [value]);
    return <div className={styles.field}>
        <label className={styles.label} htmlFor={id}>{label}</label>
        <input id={id} ref={ref} className={styles.input} name={name} type="datetime-local"/>
    </div>;
}

export function CreateElectionForm({districts, commissions}: {
    districts: readonly BodyOption[];
    commissions: readonly BodyOption[];
}) {
    const t = useTranslations("elections");
    const [kind, setKind] = useState<ElectionKind>('GENERAL_ASSEMBLY');
    const showDistrict = kind === 'DISTRICT_ASSEMBLY' || kind === 'SUPPLEMENTARY';

    return <ActionForm submitLabel={t("kkw.create.submit")}
                       action={data => createElectionAction({
                           title: text(data, 'title'),
                           kind,
                           kkwBodyId: integer(data, 'kkwBodyId') as number,
                           districtBodyId: showDistrict ? integer(data, 'districtBodyId') : undefined,
                           decisionReference: text(data, 'decisionReference'),
                       })}>
        <div className={styles.fieldGrid}>
            <TextField name="title" label={t("kkw.facts.title")}/>
            <SelectField name="kind"
                         label={t("kkw.create.kind")}
                         defaultValue={kind}
                         onChange={value => setKind(value as ElectionKind)}
                         options={ELECTION_KINDS.map(k => ({value: k, label: t(`kinds.${k}`)}))}/>
            <SelectField name="kkwBodyId"
                         label={t("kkw.create.kkwBody")}
                         required
                         emptyLabel={t("kkw.create.kkwEmpty")}
                         options={bodyOptions(commissions)}/>
            {showDistrict && <SelectField name="districtBodyId"
                                          label={t("kkw.create.districtBody")}
                                          emptyLabel={t("kkw.create.districtEmpty")}
                                          options={bodyOptions(districts)}/>}
            <TextField name="decisionReference" label={t("fields.decisionReference")}/>
        </div>
    </ActionForm>;
}

export function EditElectionForm({election, districts}: { election: Election; districts: readonly BodyOption[] }) {
    const t = useTranslations("elections");
    const showDistrict = election.kind === 'DISTRICT_ASSEMBLY' || election.kind === 'SUPPLEMENTARY';

    return <ActionForm submitLabel={t("actions.save")}
                       action={data => updateElectionAction(election.id, {
                           title: text(data, 'title'),
                           districtBodyId: showDistrict ? integer(data, 'districtBodyId') : undefined,
                           decisionReference: text(data, 'decisionReference'),
                       })}>
        <div className={styles.fieldGrid}>
            <TextField name="title" label={t("kkw.facts.title")} defaultValue={election.title}/>
            {showDistrict && <SelectField name="districtBodyId"
                                          label={t("kkw.create.districtBody")}
                                          defaultValue={election.districtBodyId ? String(election.districtBodyId) : ''}
                                          emptyLabel={t("kkw.create.districtEmpty")}
                                          options={bodyOptions(districts)}/>}
            <TextField name="decisionReference"
                       label={t("fields.decisionReference")}
                       defaultValue={election.decisionReference}/>
        </div>
    </ActionForm>;
}

const SCHEDULE_FIELDS = [
    'nominationsOpenAt', 'nominationsCloseAt', 'verificationDeadlineAt',
    'votingOpenAt', 'votingCloseAt', 'resultsAnnouncementAt',
] as const;

export function ScheduleForm({electionId, schedule}: { electionId: number; schedule: ElectionSchedule }) {
    const t = useTranslations("elections");

    return <ActionForm submitLabel={t("actions.save")}
                       action={data => putScheduleAction(electionId, {
                           nominationsOpenAt: instant(data, 'nominationsOpenAt'),
                           nominationsCloseAt: instant(data, 'nominationsCloseAt'),
                           verificationDeadlineAt: instant(data, 'verificationDeadlineAt'),
                           votingOpenAt: instant(data, 'votingOpenAt'),
                           votingCloseAt: instant(data, 'votingCloseAt'),
                           resultsAnnouncementAt: instant(data, 'resultsAnnouncementAt'),
                           reason: text(data, 'reason'),
                           decisionReference: text(data, 'decisionReference'),
                       })}>
        <div className={styles.fieldGrid}>
            {SCHEDULE_FIELDS.map(field => <DateTimeField key={field}
                                                         name={field}
                                                         label={t(`kkw.schedule.${field}`)}
                                                         value={schedule[field]}/>)}
            <TextField name="decisionReference" label={t("fields.decisionReference")}/>
            <TextField name="reason" label={t("fields.reason")}/>
        </div>
    </ActionForm>;
}

export function ParametersForm({election, bodies}: { election: Election; bodies: readonly BodyOption[] }) {
    const t = useTranslations("elections");
    const p = election.parameters;
    const locked = p != null && election.state !== 'DRAFT';
    const candidates = electableBodies(bodies, election.districtBodyId);
    const defaultTarget = p ? String(p.targetBodyId) : candidates.length === 1 ? String(candidates[0].id) : '';

    return <ActionForm submitLabel={t("actions.save")}
                       action={data => putParametersAction(election.id, {
                           targetBodyId: locked ? p.targetBodyId : integer(data, 'targetBodyId'),
                           seatsToFill: locked ? p.seatsToFill : integer(data, 'seatsToFill'),
                           seatsFull: integer(data, 'seatsFull'),
                           rollDate: text(data, 'rollDate'),
                           blankVote: data.get('blankVote') === 'true',
                           tieRule: TIE_RULES.find(rule => rule === text(data, 'tieRule')),
                           minTurnoutPercent: integer(data, 'minTurnoutPercent'),
                           reason: text(data, 'reason'),
                           decisionReference: text(data, 'decisionReference'),
                       })}>
        <div className={styles.fieldGrid}>
            <SelectField name="targetBodyId"
                         label={t("kkw.parameters.targetBody")}
                         required
                         disabled={locked}
                         defaultValue={defaultTarget}
                         emptyLabel={t("kkw.parameters.empty")}
                         options={bodyOptions(candidates)}/>
            <TextField name="seatsToFill" label={t("kkw.parameters.seatsToFill")} type="text"
                       disabled={locked}
                       defaultValue={p ? String(p.seatsToFill) : ''} required/>
            <TextField name="seatsFull" label={t("kkw.parameters.seatsFull")} type="text"
                       defaultValue={p ? String(p.seatsFull) : ''} required/>
            <TextField name="rollDate" label={t("kkw.parameters.rollDate")} type="date"
                       defaultValue={p?.rollDate ?? ''} required/>
            <SelectField name="tieRule"
                         label={t("kkw.parameters.tieRule")}
                         defaultValue={p?.tieRule ?? TIE_RULES[0]}
                         options={TIE_RULES.map(rule => ({value: rule, label: t(`kkw.parameters.tieRules.${rule}`)}))}/>
            <TextField name="minTurnoutPercent" label={t("kkw.parameters.minTurnoutPercent")}
                       defaultValue={p?.minTurnoutPercent != null ? String(p.minTurnoutPercent) : ''}/>
            <TextField name="decisionReference" label={t("fields.decisionReference")} required/>
            <TextField name="reason" label={t("fields.reason")} required={p != null}/>
        </div>
        <CheckboxField name="blankVote" label={t("kkw.parameters.blankVote")} defaultChecked={p?.blankVote ?? true}/>
    </ActionForm>;
}

export function TransitionForm({electionId, targets}: {
    electionId: number;
    targets: readonly ElectionState[];
}) {
    const t = useTranslations("elections");

    return <ActionForm submitLabel={t("actions.confirm")}
                       action={data => transitionElectionAction(electionId, {
                           target: text(data, 'target') as ElectionState,
                           reason: text(data, 'reason'),
                           decisionReference: text(data, 'decisionReference'),
                       })}>
        <div className={styles.fieldGrid}>
            <SelectField name="target"
                         label={t("kkw.transition.target")}
                         required
                         emptyLabel={t("kkw.transition.empty")}
                         options={targets.map(s => ({value: s, label: t(`states.${s}`)}))}/>
            <TextField name="decisionReference" label={t("fields.decisionReference")} required/>
            <TextField name="reason" label={t("fields.reason")}/>
        </div>
    </ActionForm>;
}

export function FreezeRollForm({electionId}: { electionId: number }) {
    const t = useTranslations("elections");

    return <ActionForm submitLabel={t("kkw.roll.freeze")}
                       action={data => freezeRollAction(electionId, text(data, 'decisionReference') ?? '')}>
        <div className={styles.fieldGrid}>
            <TextField name="decisionReference" label={t("fields.decisionReference")} required/>
        </div>
    </ActionForm>;
}
