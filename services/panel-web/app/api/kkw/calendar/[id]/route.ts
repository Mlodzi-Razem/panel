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
import { getPortalDetail } from '@/panel-api/elections/workflow';
const esc=(v:string)=>v.replace(/\\/g,'\\\\').replace(/\r?\n/g,'\\n').replace(/,/g,'\\,').replace(/;/g,'\\;');
const utc=(v:string)=>new Date(v).toISOString().replace(/[-:]/g,'').replace(/\.\d{3}Z$/,'Z');
export async function GET(_req:Request,{params}:{params:Promise<{id:string}>}){
    const id=Number((await params).id);if(!Number.isSafeInteger(id)||id<1)return new Response('Not found',{status:404});
    const result=await getPortalDetail(id);if(!result.ok)return new Response('Unavailable',{status:result.error.status});
    const e=result.data.election,s=e.schedule;
    if(e.state==='CANCELLED')return new Response('Wybory anulowane',{status:410});
    const end=s.campaignEndAt??(s.votingOpenAt?new Date(Date.parse(s.votingOpenAt)-86400000).toISOString():null);
    const periods=[['nominations','Zgłoszenia',s.nominationsOpenAt,s.nominationsCloseAt],['campaign','Kampania (od otwarcia zgłoszeń)',s.nominationsOpenAt,end],['silence','Cisza wyborcza',end,s.votingCloseAt],['vote','Głosowanie',s.votingOpenAt,s.votingCloseAt]] as const;
    const lines=['BEGIN:VCALENDAR','VERSION:2.0','PRODID:-//MR Panel//e-KKW//PL','CALSCALE:GREGORIAN'];
    const stamp=utc(new Date().toISOString());for(const [key,label,from,to] of periods){if(!from||!to||Date.parse(from)>=Date.parse(to))continue;lines.push('BEGIN:VEVENT',`UID:kkw-${id}-${key}@mlodzirazem.org`,`DTSTAMP:${stamp}`,`DTSTART:${utc(from)}`,`DTEND:${utc(to)}`,`SUMMARY:${esc(`${e.title} – ${label}`)}`,'END:VEVENT');}
    lines.push('END:VCALENDAR');return new Response(lines.join('\r\n')+'\r\n',{headers:{'Content-Type':'text/calendar; charset=utf-8','Content-Disposition':`attachment; filename="wybory-${id}.ics"`,'Cache-Control':'private, no-store'}});
}
