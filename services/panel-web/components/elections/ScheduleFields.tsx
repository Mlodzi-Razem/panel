'use client';
import {useState,type ReactNode} from 'react';
import {scheduleFields,type ElectionSchedule} from '@/panel-api/elections/types';
import {dateTime,localInput,scheduleLabels,warsawInstant} from './format';
import {proposeSchedule} from './scheduleProposal';
import styles from './Elections.module.scss';
type Field = typeof scheduleFields[number];
import {scheduleTimes} from './scheduleTimes';
export function ScheduleFields({schedule,lockedMode=false}:{schedule?:ElectionSchedule;lockedMode?:boolean}){
    const [mode,setMode]=useState(schedule?.nominationsOnAnnouncement?'announcement':'fixed');
    const [values,setValues]=useState(()=>Object.fromEntries(scheduleFields.map(k=>[k,localInput(schedule?.[k])])) as Record<Field,string>);
    function change(k:Field,part:0|1,value:string){setValues(old=>{const [d='',t='']=old[k].split('T');return {...old,[k]:part===0?`${value}T${t}`:`${d}T${value}`};});}
    const proposal=proposeSchedule(values.nominationsCloseAt);
    const [acceptedProposal,setAcceptedProposal]=useState<string|null>(null);
    const start=warsawInstant(values.campaignEndAt);const end=warsawInstant(values.votingOpenAt);
    const gapMinutes=start&&end?(Date.parse(end)-Date.parse(start))/60000:null;
    const gapValid=gapMinutes!==null&&gapMinutes>=1440;
    const duration=gapMinutes===null||gapMinutes<0?'—':`${Math.floor(gapMinutes/60)} godz. ${gapMinutes%60} min.`;
    const renderField: (k:Field)=>ReactNode = k=>{const [day='',time='']=values[k].split('T');const choices=scheduleTimes;return <fieldset key={k} className={styles.field}><legend>{scheduleLabels[k]}</legend><input aria-label={`${scheduleLabels[k]} – data`} name={`${k}Date`} type="date" value={day} onChange={e=>change(k,0,e.target.value)} required/><select aria-label={`${scheduleLabels[k]} – godzina`} name={`${k}Time`} value={choices.includes(time)?time:''} onChange={e=>change(k,1,e.target.value)} required><option value="">Wybierz godzinę</option>{choices.map(t=><option key={t} value={t}>{t}</option>)}</select>{time&&!choices.includes(time)&&<small>Dotychczas: {time}. Wybierz godzinę co 15 minut lub 23:59.</small>}</fieldset>;};
    return <><label className={styles.field}>Początek zgłaszania kandydatur<select name="nominationsMode" value={mode} onChange={e=>setMode(e.target.value)} disabled={lockedMode}><option value="fixed">W określonym terminie</option><option value="announcement">Od ogłoszenia uchwały</option></select></label>{lockedMode&&<input type="hidden" name="nominationsMode" value={mode}/>}
      {mode==='announcement'&&<p>Otwarcie naboru nastąpi w chwili ogłoszenia wyborów w systemie.{schedule?.nominationsOpenAt&&lockedMode?` Ogłoszono: ${dateTime(schedule.nominationsOpenAt)}.`:''}</p>}
      <div className={styles.fields}>{scheduleFields.filter(k=>k==='nominationsCloseAt'||(k==='nominationsOpenAt'&&mode==='fixed')).map(renderField)}</div>
      {proposal&&<div className={`${styles.subcard} ${styles.reveal}`}><strong>Proponowany dalszy harmonogram</strong><small>Propozycja: Koniec kampanii o 23:59 trzeciego dnia po zamknięciu zgłoszeń. Głosowanie od 08:00 w pierwszym poranku po upływie minimum 24 godzin ciszy, przez 24 godziny. Możesz zmienić każdy termin.</small><dl className={styles.proposalDates}>{(['campaignEndAt','votingOpenAt','votingCloseAt'] as const).map(k=><div key={k}><dt>{scheduleLabels[k]}</dt><dd>{dateTime(warsawInstant(proposal[k]))}</dd></div>)}</dl><button type="button" className={styles.proposalButton} onClick={()=>{setValues(old=>({...old,...proposal}));setAcceptedProposal(values.nominationsCloseAt);}}>Zastosuj proponowany harmonogram</button>{acceptedProposal===values.nominationsCloseAt&&<small role="status">Propozycja została wpisana do formularza. Możesz ją zmienić ręcznie przed zapisem.</small>}</div>}
      <div className={styles.fields}>{scheduleFields.filter(k=>k!=='nominationsOpenAt'&&k!=='nominationsCloseAt').map(renderField)}</div>
      <div className={`${styles.subcard} ${styles.silenceField} ${gapMinutes===null?'':gapValid?styles.silenceValid:styles.silenceInvalid}`}>
        <label className={styles.field}>Cisza wyborcza (przed głosowaniem)
          <output className={styles.silenceDuration} aria-live="polite">{duration}</output>
        </label>
        <small role="status">{gapMinutes===null?'Wybierz koniec kampanii i początek głosowania.':gapMinutes<0?'Początek głosowania nie może być przed końcem kampanii.':gapValid?'Minimum 24 godziny — spełnione.':`Brakuje ${Math.floor((1440-gapMinutes)/60)} godz. ${(1440-gapMinutes)%60} min. do wymaganego minimum.`}</small>
      </div>
      </>;
}
