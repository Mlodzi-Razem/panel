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

import React, { useState } from "react";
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
    ParityOverview,
    ElectionState,
} from "@/panel-api/elections/types";
import { ELECTION_KINDS } from "@/panel-api/elections/types";

import {ScheduleFields} from '@/components/elections/ScheduleFields';
import electionStyles from '@/components/elections/Elections.module.scss';
import {ParityPreview} from '@/components/elections/ParityPreview';
import {readSimpleSchedule} from '@/components/elections/scheduleInput';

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

function bodyOptions(bodies: readonly BodyOption[]) {
    return bodies.map(b => ({value: String(b.id), label: b.name}));
}

export function CreateElectionForm({districts, commissions}: {
    districts: readonly BodyOption[];
    commissions: readonly BodyOption[];
}) {
    const t = useTranslations("elections");
    const [kind, setKind] = useState<ElectionKind>('BODY');
    const showDistrict = kind === 'BODY' || kind === 'SUPPLEMENTARY';

    return <ActionForm submitLabel={t("kkw.create.submit")}
                       action={data => createElectionAction({
                           title: text(data, 'title'),
                           kind,
                           kkwBodyId: commissions.length===1 ? commissions[0].id : undefined,
                           districtBodyId: showDistrict && text(data,'districtBodyId') !== 'national' ? integer(data, 'districtBodyId') : undefined,
                           decisionReference: text(data, 'decisionReference'),
                       })}>
        <div className={styles.fieldGrid}>
            <TextField name="title" label={t("kkw.facts.title")} required/>
            <SelectField name="kind"
                         label={t("kkw.create.kind")}
                         defaultValue={kind}
                         onChange={value => setKind(value as ElectionKind)}
                         options={ELECTION_KINDS.filter(k=>k!=='DISTRICT_ASSEMBLY').map(k => ({value: k, label: t(`kinds.${k}`)}))}/>
            {showDistrict && <SelectField name="districtBodyId"
                                          label="Zakres wyborów"
                                          defaultValue="national"
                                          options={[{value:"national",label:"Krajowe – całe stowarzyszenie"}, ...bodyOptions(districts)]}/>}
            <TextField name="decisionReference" label={t("fields.decisionReference")} required/>
        </div>
    </ActionForm>;
}

export function EditElectionForm({election, districts}: { election: Election; districts: readonly BodyOption[] }) {
    const t = useTranslations("elections");
    const showDistrict = election.kind === 'DISTRICT_ASSEMBLY' || election.kind === 'SUPPLEMENTARY' || election.kind === 'BODY';

    return <ActionForm submitLabel={t("actions.save")}
                       action={data => updateElectionAction(election.id, {
                           title: text(data, 'title'),
                           districtBodyId: showDistrict && text(data,'districtBodyId') !== 'national' ? integer(data, 'districtBodyId') : undefined,
                           clearDistrict: showDistrict && text(data,'districtBodyId') === 'national',
                           decisionReference: text(data, 'decisionReference'),
                       })}>
        <div className={styles.fieldGrid}>
            <TextField name="title" label={t("kkw.facts.title")} defaultValue={election.title}/>
            {showDistrict && <SelectField name="districtBodyId"
                                          label="Zakres wyborów"
                                          disabled={election.parameters!=null || election.kind==='DISTRICT_ASSEMBLY'}
                                          defaultValue={election.districtBodyId ? String(election.districtBodyId) : 'national'}
                                          options={[{value:'national',label:'Krajowe – całe stowarzyszenie'}, ...bodyOptions(districts)]}/>}
            <TextField name="decisionReference"
                       label={t("fields.decisionReference")}
                       defaultValue={election.decisionReference}/>
        </div>
    </ActionForm>;
}

export function ScheduleForm({election}: {election:Election}) {
    const correction=election.state!=='DRAFT';
    return <ActionForm submitLabel="Zapisz harmonogram" action={async data=>{
        const schedule=readSimpleSchedule(data);
        if(!schedule)return {ok:false,error:{status:400,code:'SCHEDULE_INVALID',message:'Uzupełnij poprawnie daty i godziny. Cisza przed głosowaniem musi trwać co najmniej 24 godziny.'}};
        return putScheduleAction(election.id,{...schedule,reason:text(data,'reason'),decisionReference:election.decisionReference});
    }}><ScheduleFields schedule={election.schedule} lockedMode={correction}/>{correction&&<TextField name="reason" label="Uzasadnienie zmiany ogłoszonego harmonogramu" required/>}</ActionForm>;
}

export function ParametersForm({election, bodies, request, parity}: { election: Election; bodies: readonly BodyOption[]; request?: {targetId:number;seats:number}|null; parity?: ParityOverview|null }) {
    const t = useTranslations("elections");
    const p = election.parameters;
    const locked = p != null && election.state !== 'DRAFT';
    const candidates = electableBodies(bodies, election.districtBodyId);
    const defaultTarget = p ? String(p.targetBodyId) : request&&candidates.some(b=>b.id===request.targetId)?String(request.targetId):candidates.length===1?String(candidates[0].id):'';
    const [target,setTarget]=useState(defaultTarget);
    const fullByKind:Record<string,number>={NATIONAL_BOARD:7,AUDIT_COMMISSION:5,PEER_COURT:9,ELECTORAL_COMMISSION:5};
    const fixedFull=fullByKind[candidates.find(b=>String(b.id)===target)?.kind??''];
    const [seats,setSeats]=useState(p?String(p.seatsToFill):request?String(request.seats):'');
    const [full,setFull]=useState(p?String(p.seatsFull):'');

    return <ActionForm submitLabel="Zapisz organ i mandaty"
                       action={data => putParametersAction(election.id, {
                           targetBodyId: locked ? p.targetBodyId : integer(data, 'targetBodyId'),
                           seatsToFill: locked ? p.seatsToFill : integer(data, 'seatsToFill'),
                           seatsFull: locked ? p.seatsFull : fixedFull ?? integer(data, 'seatsFull'),
                           rollDate: text(data, 'rollDate'),
                           blankVote: data.get('blankVote') === 'true',
                           tieRule: p?.tieRule ?? 'KKW_DECISION',
                           minTurnoutPercent: p?.minTurnoutPercent ?? undefined,
                           reason: text(data, 'reason'),
                           decisionReference: election.decisionReference,
                       })}>
        <p>Wskaż, kogo wybieramy i ile miejsc obsadzamy. System wykorzysta te dane do utworzenia karty głosowania oraz obliczenia parytetu.</p>{request&&!p&&<small>Organ i liczba mandatów zostały wstępnie uzupełnione z zaakceptowanego wniosku.</small>}
        <div className={electionStyles.parameterLayout}>
            <div className={electionStyles.parameterFields}>
                <div className={electionStyles.parameterWide}>
                    <SelectField name="targetBodyId"
                                 label={t("kkw.parameters.targetBody")}
                                 required disabled={locked} defaultValue={defaultTarget}
                                 onChange={setTarget} emptyLabel={t("kkw.parameters.empty")}
                                 options={bodyOptions(candidates)}/>
                </div>
                <label className={styles.field}>
                    <span className={styles.label}>Liczba mandatów w tych wyborach</span>
                    <input className={styles.input} name="seatsToFill" type="number" min={1} max={fixedFull??1000} step={1} disabled={locked} value={seats} onChange={e=>setSeats(e.target.value)} required/>
                </label>
                <label className={styles.field}>
                    <span className={styles.label}>Pełny skład organu</span>
                    {fixedFull ? <input className={styles.input} value={fixedFull} readOnly aria-readonly="true"/> :
                        <input className={styles.input} name="seatsFull" type="number" min={1} max={1000} step={1} disabled={locked} value={full} onChange={e=>setFull(e.target.value)} required/>}
                    <span className={styles.hint}>{fixedFull?'Liczebność statutowa':'Łącznie z obsadzonymi miejscami'}</span>
                </label>
                <TextField name="rollDate" label="Dzień ustalenia uprawnień wyborczych" hint="Spis obejmuje osoby uprawnione na wskazany dzień. Podgląd przed tym dniem ma charakter orientacyjny." type="date"
                           defaultValue={p?.rollDate ?? (election.schedule.nominationsOpenAt?election.schedule.nominationsOpenAt.slice(0,10):'')} required/>
                {election.state!=='DRAFT'&&<TextField name="reason" label="Uzasadnienie zmiany parametrów ogłoszonych wyborów" required/>}
            </div>
            <aside className={electionStyles.parameterParity} aria-label="Podgląd parytetu">
                <ParityPreview full={fixedFull??Number(full)} seats={Number(seats)} remaining={election.kind==='SUPPLEMENTARY'&&p&&String(p.targetBodyId)===target&&parity&&parity.membersWithoutDeclaration.length===0?{female:parity.remainingFemale,nonFemale:parity.remainingNonFemale}:undefined}/>
            </aside>
        </div>
        <CheckboxField name="blankVote" label="Zezwól na oddanie głosu pustego" defaultChecked={p?.blankVote ?? true}/><small>Wyborca będzie mógł oddać kartę bez wskazania osoby kandydującej.</small>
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
