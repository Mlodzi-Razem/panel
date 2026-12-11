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
import { notFound } from 'next/navigation';
import { Badge,Card,DescriptionList,DownloadButton,ExternalButton,LinkButton,Notice,Page,TableWrap } from '@/components/page/Page';
import ApiErrorNotice from '@/components/members/ApiErrorNotice';
import { SelectField,TextAreaField } from '@/components/form/Fields';
import { GraphicField } from '@/components/elections/GraphicField';
import { KkwForm } from '@/components/elections/KkwForms';
import { getElection } from '@/panel-api/elections/elections';
import { getPortalDetail, getKkwAccess } from '@/panel-api/elections/workflow';
import {memberName} from '@/components/members/format';
import { requireMe } from '@/panel-api/members/requireMe';
import { scheduleFields } from '@/panel-api/elections/types';
import { dateTime,groupLabels,scheduleLabels,stateLabels } from '@/components/elections/format';
import styles from '@/components/elections/Elections.module.scss';
export default async function PortalDetail({params}:{params:Promise<{id:string}>}){
    const me=await requireMe();if(!me)return null;const id=Number((await params).id);if(!Number.isSafeInteger(id)||id<1)notFound();
    const [result,commissionAccess]=await Promise.all([getPortalDetail(id),getKkwAccess()]);if(!result.ok)return <Page title="Wybory" backHref="/wybory/portal" backLabel="Portal"><ApiErrorNotice error={result.error}/></Page>;
    const {election:e,questions,candidates,own,contacts,results,canEditLantern,canWithdraw,info}=result.data;
    const nativeDetail = e.state === 'VOTING' || e.state === 'RESULT_PUBLISHED' ? await getElection(id) : null;
    const votingUrl = nativeDetail?.ok && e.state === 'VOTING' ? nativeDetail.data.votingUrl : null;
    const canDownloadProtocol = nativeDetail?.ok && e.state === 'RESULT_PUBLISHED';
    const choices=questions.filter(q=>!own.some(c=>c.questionId===q.id));
    const canApply=e.canApply&&choices.length>0;
    return <Page title={e.title} subtitle={e.decisionReference} backHref="/wybory/portal" backLabel="Wszystkie wybory" actions={<>{commissionAccess.ok&&commissionAccess.data.read&&<LinkButton href={`/wybory/${id}`}>Panel komisji</LinkButton>}{canApply&&<LinkButton href="#kandydatura" primary>Zgłoś kandydaturę</LinkButton>}{votingUrl && <ExternalButton href={votingUrl}>Oddaj głos</ExternalButton>}{canDownloadProtocol && <DownloadButton href={`/api/wybory/${id}/protokol`}>Pobierz protokół PDF</DownloadButton>}<Badge>{stateLabels[e.state]}</Badge></>}>
        {(info.description||info.documents.length>0)&&<Card title="Informacje i dokumenty"><p style={{whiteSpace:'pre-wrap'}}>{info.description}</p>{info.documents.map((d,i)=><p key={i}><a href={d.url} target="_blank" rel="noopener noreferrer">{d.title}</a></p>)}</Card>}
        <Card title="Terminarz"><DescriptionList>{scheduleFields.map(key=><div key={key}><dt>{scheduleLabels[key]}</dt><dd>{key==='nominationsOpenAt'&&e.schedule.nominationsOnAnnouncement?<>Od ogłoszenia uchwały{e.schedule.nominationsOpenAt?` (${dateTime(e.schedule.nominationsOpenAt)})`:''}</>:dateTime(key==='campaignEndAt'?(e.schedule[key]??(e.schedule.votingOpenAt?new Date(Date.parse(e.schedule.votingOpenAt)-86400000).toISOString():null)):e.schedule[key])}</dd></div>)}</DescriptionList><p><strong>Cisza wyborcza:</strong> {dateTime(e.schedule.campaignEndAt??(e.schedule.votingOpenAt?new Date(Date.parse(e.schedule.votingOpenAt)-86400000).toISOString():null))} – {dateTime(e.schedule.votingCloseAt)}.</p><a href={`/api/kkw/calendar/${id}`}>Pobierz terminarz (.ics)</a></Card>
        <Card title="Kontakt z komisją"><p><a href="mailto:kkw@mlodzirazem.org">kkw@mlodzirazem.org</a></p><h3>Osoby odpowiedzialne za wybory</h3>{!contacts.length&&<p>Nie przydzielono jeszcze osób odpowiedzialnych.</p>}{contacts.map(c=><p key={c.memberId}>{c.name}{c.email&&<> · <a href={`mailto:${c.email}`}>{c.email}</a></>}</p>)}</Card>
        {e.requester&&<Card title="Zgłoszenie wyborów"><p>{e.requester.name}</p></Card>}
        <Card title={own.length>0?"Moje kandydatury i latarniki":"Kandydowanie"} id="kandydatura">{own.map(c=><div key={c.id} className={own.length>1?styles.candidacySection:styles.stack}><strong>{questions.find(q=>q.id===c.questionId)?.title}</strong><p><strong>Kandydatura:</strong> {c.withdrawn?'Wycofana':c.decision==='ACCEPTED'?'Przyjęta':c.decision==='REJECTED'?'Odrzucona':'Oczekuje na weryfikację'}</p>{!c.withdrawn&&c.decision==null&&c.versions.some(v=>v.status==='APPROVED')&&<Notice>Treść latarnika została zatwierdzona. Publikacja nastąpi po przyjęciu kandydatury.</Notice>}{c.reason&&<p>{c.reason}</p>}{canEditLantern&&!c.withdrawn&&c.decision!=='REJECTED'&&c.versions[0]?.status==='REJECTED'&&<Notice tone="warning">Ostatnia wersja latarnika została odrzucona. Prześlij poprawioną wersję w formularzu poniżej.</Notice>}{c.versions.map(v=><details className={styles.historyDisclosure} key={v.id}><summary>{({PENDING:'Oczekuje',APPROVED:'Treść zatwierdzona',REJECTED:'Treść odrzucona',SUPERSEDED:'Zastąpiona'} as Record<string,string>)[v.status]??v.status} · {dateTime(v.createdAt)}</summary><p style={{whiteSpace:'pre-wrap'}}>{v.content||'Osoba członkowska nie załączyła tekstu latarnika.'}</p>{v.graphic&&<img src={v.graphic} alt="Grafika latarnika" style={{maxWidth:'100%',maxHeight:400}}/>}{v.note&&<p>{v.note}</p>}</details>)}{canEditLantern&&!c.withdrawn&&c.decision!=='REJECTED'&&<KkwForm op="edit" id={id} label="Prześlij nową wersję latarnika"><input type="hidden" name="candidacyId" value={c.id}/><p>{memberName(me.member.fields)} · nr legitymacji: {String(me.member.fields.memberId??'—')} · {c.parityGroup?groupLabels[c.parityGroup]:'—'}</p><TextAreaField name="content" label="Treść latarnika (opcjonalna)" defaultValue={c.versions[0]?.content} maxLength={12000}/><GraphicField label="Nowa grafika" allowRemove/><p>Jeśli kandydatura jest przyjęta, ostatnia zatwierdzona wersja pozostaje widoczna do czasu akceptacji nowej.</p></KkwForm>}{canWithdraw&&!c.withdrawn&&c.decision!=='REJECTED'&&<KkwForm op="withdraw" id={id} label="Wycofaj kandydaturę"><input type="hidden" name="candidacyId" value={c.id}/><TextAreaField name="content" label="Powód wycofania" maxLength={500} required/></KkwForm>}</div>)}
        {canApply?<div className={styles.stack}><div className={styles.inline}><Badge tone="success">Nabór otwarty</Badge>{own.length>0&&<strong>Nowa kandydatura</strong>}</div><KkwForm op="apply" id={id} label="Zgłoś kandydaturę i latarnik" reset><p><strong>Imię i nazwisko:</strong> {memberName(me.member.fields)}<br/><strong>Numer legitymacji:</strong> {String(me.member.fields.memberId??'—')}</p>{choices.length===1?<><input type="hidden" name="questionId" value={choices[0].id}/><p><strong>Wybory do:</strong> {choices[0].title}</p></>:<SelectField name="questionId" label="Wybory do" options={choices.map(q=>({value:String(q.id),label:q.title}))} required emptyLabel="Wybierz"/>}<SelectField name="parityGroup" label="Deklaracja grupy parytetowej" options={Object.entries(groupLabels).map(([value,label])=>({value,label}))} required emptyLabel="Wybierz"/><TextAreaField name="content" label="Tekst latarnika (opcjonalnie)" maxLength={12000}/><GraphicField label="Grafika latarnika (opcjonalna)"/><label className={styles.inline}><input type="checkbox" name="consent" value="true" required/> Potwierdzam wolę kandydowania</label><small>Po przyjęciu kandydatury w portalu będą widoczne imię, nazwisko, numer legitymacji, parytet i zatwierdzony latarnik.</small></KkwForm></div>:(own.length===0||choices.length>0)&&<p className={styles.muted}>{questions.length===0?'Komisja nie skonfigurowała jeszcze organu i karty głosowania.':(e.applicationStatus??'Nabór nie jest otwarty dla Twojego konta.')}</p>}</Card>
        <Card title="Zatwierdzone kandydatury i latarniki">{!candidates.length&&<Notice>Nie opublikowano jeszcze kandydatur.</Notice>}{candidates.map(c=><div className={styles.subcard} key={c.candidacyId}><strong>{c.name}</strong><p>{questions.find(q=>q.id===c.questionId)?.title}</p><p>Nr legitymacji: {c.memberNumber||'—'} · {c.parityGroup?groupLabels[c.parityGroup]:'—'}</p>{c.graphic&&<img src={c.graphic} alt="Grafika latarnika" style={{maxWidth:'100%',maxHeight:400}}/>}<p style={{whiteSpace:'pre-wrap'}}>{c.lantern||(c.pendingLantern?'Latarnik oczekuje na zatwierdzenie.':'Osoba członkowska nie załączyła tekstu latarnika.')}</p></div>)}</Card>
        {results.length>0&&<Card title="Wyniki"><TableWrap><thead><tr><th>Osoba</th><th>Głosy</th><th>Wynik</th></tr></thead><tbody>{results.map((r,i)=><tr key={i}><td>{r.name}</td><td>{r.votesFor != null ? `Za: ${r.votesFor} · Przeciw: ${r.votesAgainst ?? 0} · Wstrzymane: ${r.votesAbstain ?? 0}` : r.votes}</td><td>{({ELECTED:"Wybrano",SKIPPED_PARITY:"Pominięto – parytet",NOT_ELECTED:"Nie wybrano",REJECTED_BY_VOTERS:"Brak akceptacji"} as Record<string,string>)[r.outcome] ?? r.outcome}</td></tr>)}</tbody></TableWrap></Card>}
    </Page>;
}
