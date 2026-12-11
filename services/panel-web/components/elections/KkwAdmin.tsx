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
import { Card,Notice,Badge } from '@/components/page/Page';
import { CheckboxField,SelectField,TextAreaField } from '@/components/form/Fields';
import { KkwForm } from './KkwForms';
import type { KkwAdmin as Data } from '@/panel-api/elections/workflow';
import { dateTime } from './format';
import styles from './Elections.module.scss';
const lanternStatus: Record<string,string> = {
    PENDING:'Oczekuje na weryfikację', APPROVED:'Treść zatwierdzona',
    REJECTED:'Treść odrzucona', SUPERSEDED:'Zastąpiony nowszą wersją',
};
type Candidate = {id:number;candidateName:string;candidateMemberId:number;decision?:string|null;withdrawnAt?:string|null;consentAt?:string|null};

export default function KkwAdmin({id,data,manage,editable}:{
    id:number;data:Data;manage:boolean;editable:boolean;
}){
    return <>{data.linkedRequest&&<Card title="Wniosek źródłowy"><p>{data.linkedRequest.title} · mandaty: {data.linkedRequest.seats}</p>{data.linkedRequest.rationale&&<p style={{whiteSpace:"pre-wrap"}}>{data.linkedRequest.rationale}</p>}<a href={`/wybory/wnioski/${data.linkedRequest.id}`}>Historia wniosku</a></Card>}<Card title="Informacje i dokumenty wyborów"><p style={{whiteSpace:'pre-wrap'}}>{data.info.description||'Brak dodatkowego opisu.'}</p>{data.info.documents.map((d,i)=><p key={i}><a href={d.url} target="_blank" rel="noopener noreferrer">{d.title}</a></p>)}{manage&&editable&&<KkwForm op="info" id={id} label="Zapisz informacje"><TextAreaField name="description" label="Opis wyborów" maxLength={8000} defaultValue={data.info.description}/><TextAreaField name="documents" label="Dokumenty – każda linia: nazwa | https://adres" defaultValue={data.info.documents.map(d=>`${d.title} | ${d.url}`).join('\n')} maxLength={44000}/></KkwForm>}</Card>        <Card title="Przydział organizacyjny KKW" hint="Osoby prowadzące procedurę, niezależnie od powierników Beleniosa.">{data.contacts.map(c=><p key={c.memberId}>{c.name} {c.email??''}</p>)}{!data.contacts.length&&<Notice>Nie przydzielono osób prowadzących.</Notice>}{manage&&editable&&<KkwForm op="assign" id={id} label="Zapisz przydział"><div className={styles.fields}>{[0,1,2].map(i=><SelectField key={i} name="memberIds" label={`Osoba ${i+1}`} options={data.available.map(c=>({value:String(c.memberId),label:c.name}))} defaultValue={String(data.contacts[i]?.memberId??'')} emptyLabel="Nie wybrano" required={i===0}/>)}</div></KkwForm>}{manage&&editable&&data.available.length>=2&&<KkwForm op="draw" id={id} label="Wylosuj dwie osoby">{data.available.map(c=><CheckboxField key={c.memberId} name="memberIds" value={String(c.memberId)} label={`Wyłącz: ${c.name}`}/>)}</KkwForm>}</Card></>;
}

export function LanternReview({id,data,manage,candidates,currentMemberId}:{
    id:number;data:Data;manage:boolean;candidates:Candidate[];currentMemberId:number;
}){
    const pending=data.lanterns.filter(v=>v.status==='PENDING');
    const history=data.lanterns.filter(v=>v.status!=='PENDING');
    const renderVersion=(v:Data['lanterns'][number])=>{
        const c=candidates.find(c=>c.id===v.candidacyId);
        const blocked=!c?'Nie znaleziono kandydatury.':!manage?'Nie masz uprawnień do rozpatrywania latarników.':c.candidateMemberId===currentMemberId?'Nie możesz rozpatrzyć własnego latarnika. Zaloguj się na konto innej uprawnionej osoby z KKW.':c.withdrawnAt?'Kandydatura została wycofana.':c.decision==='REJECTED'?'Kandydatura została odrzucona.':!data.lanternReviewOpen?'Weryfikacja treści jest zamknięta (etap wyborów lub cisza wyborcza).':null;
        const visible=!!c&&!c.withdrawnAt&&c.decision==='ACCEPTED'&&!!c.consentAt;
        const currentApproved=data.lanterns.filter(x=>x.candidacyId===v.candidacyId&&x.status==='APPROVED').every(x=>x.id<=v.id);
        const body=<>
            <div className={styles.inline}><Badge tone={v.status==='PENDING'?'warning':v.status==='APPROVED'?'success':v.status==='REJECTED'?'danger':'muted'}>{lanternStatus[v.status]??v.status}</Badge><small>{dateTime(v.createdAt)}</small></div>
            <p><strong>Kandydatura:</strong> {c?.withdrawnAt?'Wycofana':c?.decision==='ACCEPTED'?'Przyjęta':c?.decision==='REJECTED'?'Odrzucona':'Oczekuje na weryfikację'}</p>
            {v.status==='APPROVED'&&<Notice>{!currentApproved?'Zatwierdzona wersja archiwalna.':visible?'Aktualna zatwierdzona wersja dostępna w portalu.':'Treść zatwierdzona. Publikacja nastąpi po przyjęciu kandydatury, jeżeli wyrażono zgodę i nie wycofano zgłoszenia.'}</Notice>}
            {v.status==='REJECTED'&&<Notice>Ta wersja została już odrzucona. Jeżeli nadal trwa nabór lub kampania i osoba kandydująca ma uprawnienia, może przesłać poprawiony latarnik. Rozpatrzysz wtedy nową wersję.</Notice>}
            <p style={{whiteSpace:'pre-wrap',overflowWrap:'anywhere'}}>{v.content||'Osoba członkowska nie załączyła tekstu latarnika.'}</p>
            {v.graphic&&<img src={v.graphic} alt="Grafika latarnika" style={{maxWidth:'100%',maxHeight:400,objectFit:'contain'}}/>}
            {v.note&&<p><strong>Uzasadnienie odrzucenia:</strong> {v.note}</p>}
            {v.status==='PENDING'&&(blocked?<Notice tone="warning">{blocked}</Notice>:<>
                <KkwForm op="lantern" id={id} label="Zatwierdź latarnik">
                    <input type="hidden" name="candidacyId" value={v.candidacyId}/>
                    <input type="hidden" name="versionId" value={v.id}/>
                    <input type="hidden" name="decision" value="approve"/>
                </KkwForm>
                <details className={styles.historyDisclosure}><summary>Odrzuć latarnik</summary>
                    <KkwForm op="lantern" id={id} label="Odrzuć latarnik">
                        <input type="hidden" name="candidacyId" value={v.candidacyId}/>
                        <input type="hidden" name="versionId" value={v.id}/>
                        <input type="hidden" name="decision" value="reject"/>
                        <TextAreaField name="note" label="Uzasadnienie odrzucenia" maxLength={2000} required/>
                    </KkwForm>
                </details>
            </>)}
        </>;
        return v.status==='PENDING'?<div className={styles.subcard} key={v.id}><h3>{c?.candidateName??`Kandydatura #${v.candidacyId}`}</h3>{body}</div>:<details className={styles.historyDisclosure} key={v.id}><summary>{c?.candidateName??`Kandydatura #${v.candidacyId}`} · {lanternStatus[v.status]??v.status} · {dateTime(v.createdAt)}</summary>{body}</details>;
    };
    return <>
        <Card title={`Do weryfikacji (${pending.length})`} id="latarniki">
            <Notice>Treść można zatwierdzić niezależnie od decyzji o kandydaturze. Publikacja następuje dopiero po przyjęciu kandydatury.</Notice>
            {!pending.length&&<Notice>Brak latarników oczekujących na rozpatrzenie.</Notice>}
            {pending.map(renderVersion)}
        </Card>
        <Card title={`Rozpatrzone i archiwalne (${history.length})`}>
            {!history.length&&<Notice>Brak rozpatrzonych wersji.</Notice>}
            {history.map(renderVersion)}
        </Card>
    </>;
}
