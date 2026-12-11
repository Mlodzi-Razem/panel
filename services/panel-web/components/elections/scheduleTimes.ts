export const scheduleTimes = [...Array.from({length:96},(_,i)=>`${String(Math.floor(i/4)).padStart(2,'0')}:${String(i%4*15).padStart(2,'0')}`),'23:59'];
export function isScheduleTime(time:string):boolean {return scheduleTimes.includes(time);}
