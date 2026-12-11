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
import {Badge,Card,DescriptionList,LinkButton,Notice,Page} from '@/components/page/Page';
import ApiErrorNotice from '@/components/members/ApiErrorNotice';
import {SelectField,TextField,TextAreaField} from '@/components/form/Fields';
import {RequestForm,KkwForm} from '@/components/elections/KkwForms';
import {getKkwAccess,getKkwOptions,getKkwRequests,type KkwOptions,type KkwRequest} from '@/panel-api/elections/workflow';
import {requireMe} from '@/panel-api/members/requireMe';
import {scheduleFields} from '@/panel-api/elections/types';
import {dateTime,scheduleLabels} from '@/components/elections/format';
import styles from '@/components/elections/Elections.module.scss';
const statuses={PENDING:'Oczekuje',CORRECTION:'Do uzupełnienia',REJECTED:'Odrzucony',APPROVED:'Zatwierdzony'};
function RequestCard({r,memberId,options,canSubmit}:{r:KkwRequest;memberId:number;options:KkwOptions|null;canSubmit:boolean}){
    const own=r.requesterId===memberId;
    const review=r.status==='PENDING'&&r.canManage&&!own;
    return <details className={styles.historyDisclosure} open={review||undefined}>
        <summary>{r.title} · <Badge tone={r.status==='PENDING'?'warning':r.status==='APPROVED'?'success':'neutral'}>{statuses[r.status]}</Badge></summary>
        <div className={styles.stack}>
            <DescriptionList>
                <div><dt>Organ</dt><dd>{options?.targets.find(o=>o.id===r.targetId)?.name??r.targetId}</dd></div>
                <div><dt>Zgłaszający</dt><dd>{r.requesterName??`#${r.requesterId}`}</dd></div>
                <div><dt>Mandaty</dt><dd>{r.seats}</dd></div>
                <div><dt>Złożono</dt><dd>{dateTime(r.createdAt)}</dd></div>
                {scheduleFields.map(key=><div key={key}><dt>{scheduleLabels[key]}</dt><dd>{key==='nominationsOpenAt'&&r.schedule.nominationsOnAnnouncement?'Od ogłoszenia uchwały':dateTime(r.schedule[key])}</dd></div>)}
            </DescriptionList>
            {r.rationale&&<p style={{whiteSpace:'pre-wrap'}}>{r.rationale}</p>}
            {r.note&&<Notice>{r.note}</Notice>}
            {r.status==='PENDING'&&own&&<Notice tone="info">Wniosek oczekuje na rozpatrzenie przez KKW. {r.canManage?'Nie możesz zatwierdzić własnego wniosku — musi to zrobić inna uprawniona osoba z komisji.':'Po zatwierdzeniu komisja przygotuje i ogłosi wybory.'}</Notice>}
            {r.status==='PENDING'&&!own&&!r.canManage&&<Notice>Masz dostęp do wniosku, ale nie masz uprawnienia do jego rozpatrzenia.</Notice>}
            <div className={styles.inline}><LinkButton href={`/wybory/wnioski/${r.id}`}>Historia wniosku</LinkButton>{r.electionId&&r.canManage&&<LinkButton href={`/wybory/${r.electionId}`} primary>Otwórz projekt wyborów</LinkButton>}</div>
            {r.electionId&&r.canManage&&<p>Przed ogłoszeniem zapisz organ i mandaty oraz skonfiguruj powierników.</p>}
            {r.status==='CORRECTION'&&own&&(canSubmit?(options&&<RequestForm request={r} options={options}/>):<p>Nie masz już aktywnego mandatu uprawniającego do ponownego złożenia wniosku.</p>)}
            {review&&<KkwForm op="decision" id={r.id} label="Zapisz decyzję"><input type="hidden" name="revision" value={r.revision}/><SelectField name="decision" label="Decyzja" options={[{value:'APPROVED',label:'Zatwierdź i utwórz projekt'},{value:'CORRECTION',label:'Do uzupełnienia'},{value:'REJECTED',label:'Odrzuć'}]} required emptyLabel="Wybierz decyzję"/><TextField name="reference" label="Sygnatura uchwały (przy akceptacji)" maxLength={200}/><TextAreaField name="note" label="Uzasadnienie (przy zwrocie lub odrzuceniu)" maxLength={2000}/></KkwForm>}
        </div>
    </details>;
}
export default async function Requests(){
    const me=await requireMe(); if(!me)return null;
    const [options,requests,access]=await Promise.all([getKkwOptions(),getKkwRequests(),getKkwAccess()]);
    const rows=requests.ok?requests.data:[];
    const canSubmit=access.ok&&access.data.canSubmitRequest;
    const canRead=access.ok&&access.data.read;
    const pending=rows.filter(r=>r.status==='PENDING'&&r.canManage&&r.requesterId!==me.member.id);
    const mine=rows.filter(r=>r.requesterId===me.member.id);
    const others=rows.filter(r=>r.requesterId!==me.member.id&&!pending.includes(r));
    const render=(r:KkwRequest)=><RequestCard key={r.id} r={r} memberId={me.member.id} options={options.ok?options.data:null} canSubmit={canSubmit}/>;
    if (!access.ok) return <Page title="Wnioski wyborcze" backHref="/wybory/portal"><ApiErrorNotice error={access.error}/></Page>;
    if (!canSubmit&&!canRead&&rows.length===0) return <Page title="Wnioski wyborcze" backHref="/wybory/portal"><Notice>Składanie wniosków jest dostępne dla osób z aktywnym mandatem w uprawnionym organie.</Notice></Page>;
    return <Page title="Wnioski wyborcze" backHref={access.ok&&access.data.read?"/wybory":"/wybory/portal"} backLabel={access.ok&&access.data.read?"Panel KKW":"Portal wyborczy"}>
        {!requests.ok&&<ApiErrorNotice error={requests.error}/>}
        {access.ok&&access.data.manage&&<Card title={`Do rozpatrzenia (${pending.length})`} id="do-rozpatrzenia">{!pending.length&&<Notice>Brak wniosków, które możesz rozpatrzyć. Własne wnioski są widoczne w sekcji poniżej.</Notice>}<div className={styles.stack}>{pending.map(render)}</div></Card>}
        <Card title="Moje wnioski">{!mine.length&&<Notice>Nie złożono wniosków.</Notice>}<div className={styles.stack}>{mine.map(render)}</div></Card>
        {others.length>0&&<Card title="Pozostałe wnioski komisji"><div className={styles.stack}>{others.map(render)}</div></Card>}
        {canSubmit&&<Card title="Wniosek o zarządzenie wyborów">{options.ok?<RequestForm options={options.data}/>:<ApiErrorNotice error={options.error}/>}</Card>}
    </Page>;
}
