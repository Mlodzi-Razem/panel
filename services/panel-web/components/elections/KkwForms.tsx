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
 'use client';
import {useState} from 'react';
import {useRouter} from 'next/navigation';
import ActionForm from '@/components/form/ActionForm';
import { SelectField, TextField } from '@/components/form/Fields';
import { kkwAction, type KkwOperation } from '@/app/actions/kkw';
import type { KkwOptions, KkwRequest } from '@/panel-api/elections/workflow';
import {ScheduleFields} from './ScheduleFields';
import styles from './Elections.module.scss';
import {ParityPreview} from './ParityPreview';
export function KkwForm({op,id=0,label,children,reset=false}:{op:KkwOperation;id?:number;label:string;children?:React.ReactNode;reset?:boolean}){
    const router=useRouter();
    return <ActionForm action={async fd=>{if(!window.confirm(`Potwierdź: ${label}.`))return {ok:false,error:{status:400,code:'CANCELLED',message:'Anulowano'}};return kkwAction(op,id,fd);}} submitLabel={label} successMessage="Zapisano." resetOnSuccess={reset} onSuccess={()=>router.refresh()}>{children}</ActionForm>;
}
export function RequestForm({options,request}:{options:KkwOptions;request?:KkwRequest}){
    const [target,setTarget]=useState(request?String(request.targetId):'');
    const [kind,setKind]=useState(request?.kind??'BODY');
    const [seats,setSeats]=useState(request?String(request.seats):'');
    const fullByKind:Record<string,number>={NATIONAL_BOARD:7,AUDIT_COMMISSION:5,PEER_COURT:9,ELECTORAL_COMMISSION:5};
    const selected=options.targets.find(o=>String(o.id)===target);
    const full=fullByKind[selected?.kind??''];
    const targets=[...options.targets].sort((a,b)=>Number(a.kind==='DISTRICT_BOARD')-Number(b.kind==='DISTRICT_BOARD')||a.name.localeCompare(b.name,'pl'));
    return <KkwForm op={request?'revise':'request'} id={request?.id} label={request?'Prześlij poprawiony wniosek':'Złóż wniosek'}>
        {request&&<input type="hidden" name="revision" value={request.revision}/>}
        <TextField name="title" label="Nazwa wyborów" defaultValue={request?.title} maxLength={200} required/>
        <input type="hidden" name="commissionId" value={request?.commissionId??(options.commissions.length===1?options.commissions[0].id:'')}/>
        <SelectField name="targetId" label="Organ" options={targets.map(o=>({value:String(o.id),label:`${o.kind==='DISTRICT_BOARD'?'Okręgowe':'Krajowe'} · ${o.name}`}))} onChange={setTarget} defaultValue={request?String(request.targetId):''} required emptyLabel="Wybierz organ"/>
        <SelectField name="kind" label="Rodzaj wyborów" options={[{value:'BODY',label:'Kadencyjne / zwyczajne'},{value:'SUPPLEMENTARY',label:'Uzupełniające'}]} defaultValue={request?.kind??'BODY'} onChange={v=>setKind(v as typeof kind)} required/>
        <label className={styles.field}>Mandaty do obsadzenia<input name="seats" type="number" min={1} max={full??1000} step={1} value={seats} onChange={e=>setSeats(e.target.value)} required/></label>{full?<ParityPreview full={full} seats={Number(seats)}/>:kind==='BODY'&&Number(seats)>0?<><ParityPreview full={Number(seats)} seats={Number(seats)}/><small>Podgląd zakłada wybór całego składu organu. Komisja potwierdzi jego liczebność w parametrach wyborów.</small></>:kind==='SUPPLEMENTARY'&&<small>Limit parytetu zależy od pełnego składu organu i pozostałych mandatów, a nie od liczby wakatów.</small>}
        <ScheduleFields schedule={request?.schedule}/>
    </KkwForm>;
}
