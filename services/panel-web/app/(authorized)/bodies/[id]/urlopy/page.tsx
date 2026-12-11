import {notFound} from 'next/navigation';
import {Badge,Card,LinkButton,Page,TableWrap} from '@/components/page/Page';
import ApiErrorNotice from '@/components/members/ApiErrorNotice';
import {getLeave} from '@/panel-api/members/leave';
import {requireMe} from '@/panel-api/members/requireMe';
import {LeaveForm,CancelLeave} from '@/components/bodies/LeaveForm';
function days(year:number,month:number,periods:{start:string;end:string}[]){
    const n=new Date(Date.UTC(year,month,0)).getUTCDate();const values:string[]=[];
    for(let d=1;d<=n;d++){const day=String(d).padStart(2,'0');const iso=`${year}-${String(month).padStart(2,'0')}-${day}`;if(periods.some(p=>p.start<=iso&&p.end>=iso))values.push(day);}
    return values.join(', ');
}
export default async function LeavePage({params,searchParams}:{params:Promise<{id:string}>;searchParams:Promise<{year?:string}>}){
    if(!await requireMe())return null;const id=Number((await params).id);if(!Number.isSafeInteger(id)||id<1)notFound();
    const raw=(await searchParams).year;const current=Number(new Intl.DateTimeFormat('en',{year:'numeric',timeZone:'Europe/Warsaw'}).format(new Date()));const year=raw?Number(raw):current;if(!Number.isInteger(year)||year<2000||year>2100)notFound();
    const result=await getLeave(id,year);if(!result.ok){if(result.error.status===403||result.error.status===404)notFound();return <Page title="Kalendarz urlopów"><ApiErrorNotice error={result.error}/></Page>;}
    const {bodyName,ownId,people,periods}=result.data;
    return <Page title="Kalendarz urlopów" subtitle={bodyName} backHref={`/bodies/${id}`} backLabel="Organ">
      <Card title={`Rok ${year}`}><div style={{display:'flex',gap:12,flexWrap:'wrap'}}>{year>2000&&<LinkButton href={`?year=${year-1}`}>← {year-1}</LinkButton>}<LinkButton href={`?year=${current}`}>Bieżący rok</LinkButton>{year<2100&&<LinkButton href={`?year=${year+1}`}>{year+1} →</LinkButton>}</div>
      <div style={{overflowX:'auto'}}><TableWrap><thead><tr><th>Osoba członkowska organu</th><th>Czy jest aktualnie na urlopie?</th>{Array.from({length:12},(_,i)=><th key={i}>{year}-{String(i+1).padStart(2,'0')}</th>)}</tr></thead><tbody>{people.map(p=><tr key={p.id}><td>{p.name}</td><td><Badge tone={p.away?'warning':'muted'}>{p.away?'TAK':'NIE'}</Badge></td>{Array.from({length:12},(_,i)=><td key={i} style={{minWidth:90}}>{days(year,i+1,periods.filter(v=>v.memberId===p.id))||'—'}</td>)}</tr>)}</tbody></TableWrap></div><p>Dni urlopu podano w formacie DD. Kalendarz dotyczy aktualnego składu organu.</p></Card>
      <Card title="Zgłoś własny urlop"><LeaveForm id={id}/></Card><Card title="Moje wpisy w wybranym roku">{periods.filter(p=>p.memberId===ownId).map(p=><div key={p.id}><p>{p.start} – {p.end}</p><CancelLeave id={id} period={p.id}/></div>)}{!periods.some(p=>p.memberId===ownId)&&<p>Brak wpisów.</p>}</Card>
    </Page>;
}
