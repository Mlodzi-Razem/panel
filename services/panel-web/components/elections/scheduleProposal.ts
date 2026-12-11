import {localInput,warsawInstant} from './format';
import {isScheduleTime} from './scheduleTimes';
const hour=3600000;
function calendarDay(day:string,offset:number):string {
    return new Date(Date.parse(`${day}T12:00:00Z`)+offset*24*hour).toISOString().slice(0,10);
}
// Choose a valid local quarter-hour, even across a DST transition.
function validQuarterAtOrAfter(timestamp:number):string|null{
    for(let i=0;i<16;i++){
        const candidate=new Date(timestamp+i*15*60000).toISOString();
        const local=localInput(candidate);
        if(warsawInstant(local)===candidate)return local;
    }
    return null;
}
export function proposeSchedule(nominationsClose:string){
    const close=warsawInstant(nominationsClose);
    if(!close||!isScheduleTime(nominationsClose.split('T')[1]??''))return null;
    const campaignDay=calendarDay(nominationsClose.slice(0,10),3);
    const campaignEndAt=`${campaignDay}T23:59`;
    const campaign=warsawInstant(campaignEndAt);
    if(!campaign)return null;
    // First morning (08:00 Warsaw) after at least 24 actual hours of silence.
    let votingOpenAt:string|null=null;
    let open:string|null=null;
    for(let offset=1;offset<=4;offset++){
        const morning=`${calendarDay(campaignDay,offset)}T08:00`;
        const instant=warsawInstant(morning);
        if(instant&&Date.parse(instant)-Date.parse(campaign)>=24*hour){votingOpenAt=morning;open=instant;break;}
    }
    if(!open||!votingOpenAt)return null;
    const votingCloseAt=validQuarterAtOrAfter(Date.parse(open)+24*hour);
    if(!votingCloseAt)return null;
    return {campaignEndAt,votingOpenAt,votingCloseAt};
}
