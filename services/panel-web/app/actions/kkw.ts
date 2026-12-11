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
 'use server';
import * as z from 'zod';
import { revalidatePath } from 'next/cache';
import { denyUnlessSignedIn, fail, invalid, parseId, text } from '@/app/actions/common';
import { apiCall, type ApiRequest } from '@/panel-api/members/client';
import type { ActionResult } from '@/panel-api/members/types';
import { groups } from '@/panel-api/elections/types';
import {readSimpleSchedule} from '@/components/elections/scheduleInput';
import {optionalGraphicFile} from '@/components/elections/graphicLimits';
const id = z.number().int().positive().max(Number.MAX_SAFE_INTEGER);
const content = z.string().trim().max(12000);
async function graphic(fd:FormData, remove = false):Promise<string|undefined|null>{
    const f=optionalGraphicFile(fd.get('graphic'),remove);
    if(f===undefined||f===null)return f;
    return `data:${f.type};base64,${Buffer.from(await f.arrayBuffer()).toString('base64')}`;
}
const operation = z.enum(['apply','edit','withdraw','lantern','assign','draw','info','request','revise','decision']);
export type KkwOperation = z.infer<typeof operation>;
export async function kkwAction(op:KkwOperation, key:number, fd:FormData):Promise<ActionResult> {
    const denied=await denyUnlessSignedIn(); if(denied) return denied;
    if(!operation.safeParse(op).success || (op!=='request' && !id.safeParse(key).success)) return invalid('id');
    let req:ApiRequest;
    const candidacyId=parseId(fd.get('candidacyId'));
    switch(op) {
        case 'apply': {
            const parsed=z.object({questionId:id,parityGroup:z.enum(groups),content:z.string().max(12000),consent:z.literal(true)}).safeParse({questionId:parseId(fd.get('questionId')),parityGroup:text(fd,'parityGroup'),content:text(fd,'content'),consent:fd.get('consent')==='true'});
            if(!parsed.success) return invalid('questionId','parityGroup','content','consent');
            const image=await graphic(fd);if(image===null)return {ok:false,error:{status:400,code:'KKW_GRAPHIC_INVALID',message:'Grafika musi być niepustym plikiem PNG lub JPEG do 10 MB.',fields:['graphic']}};
            req={method:'POST',path:`/kkw/portal/${key}/apply`,body:{...parsed.data,graphic:image}}; break;
        }
        case 'edit': {
            const value=content.safeParse(text(fd,'content'));
            if(!id.safeParse(candidacyId).success || !value.success) return invalid('content');
            const removeGraphic=fd.get('removeGraphic')==='true';
            const image=await graphic(fd,removeGraphic);if(image===null)return {ok:false,error:{status:400,code:'KKW_GRAPHIC_INVALID',message:'Grafika musi być niepustym plikiem PNG lub JPEG do 10 MB.',fields:['graphic']}};
            req={method:'PUT',path:`/kkw/portal/${key}/lantern/${candidacyId}`,body:{content:value.data,graphic:image,removeGraphic}}; break;
        }
        case 'withdraw': {
            const value=z.string().min(1).max(500).safeParse(text(fd,'content'));
            if(!id.safeParse(candidacyId).success || !value.success) return invalid('content');
            req={method:'POST',path:`/kkw/portal/${key}/withdraw/${candidacyId}`,body:{content:value.data}};break;
        }
        case 'lantern': {
            const version=parseId(fd.get('versionId')); const decision=text(fd,'decision'); const note=text(fd,'note');
            if(!id.safeParse(candidacyId).success || !id.safeParse(version).success || !['approve','reject'].includes(decision) || note.length>2000 || (decision==='reject' && !note)) return invalid('decision','note');
            req={method:'POST',path:`/kkw/admin/${key}/lantern/${candidacyId}/${version}`,body:{approve:decision==='approve',note}}; break;
        }
        case 'assign': {
            const selected=z.array(id).min(1).max(3).refine(a=>new Set(a).size===a.length).safeParse(fd.getAll('memberIds').filter(v=>v!=='').map(parseId));
            if(!selected.success) return invalid('memberIds');
            req={method:'PUT',path:`/kkw/admin/${key}/assignments`,body:{memberIds:selected.data}}; break;
        }
        case 'draw': {
            const selected=z.array(id).max(100).safeParse(fd.getAll('memberIds').filter(v=>v!=='').map(parseId));
            if(!selected.success)return invalid('memberIds');req={method:'POST',path:`/kkw/admin/${key}/draw`,body:{memberIds:selected.data}};break;
        }
        case 'info': {
            const description=text(fd,'description');const raw=text(fd,'documents');const rows=raw?raw.split(/\r?\n/).filter(s=>s.trim()):[];
            const docs=rows.map(s=>{const i=s.indexOf('|');return {title:i<0?'':s.slice(0,i).trim(),url:i<0?'':s.slice(i+1).trim()};});
            const parsed=z.object({description:z.string().max(8000),documents:z.array(z.object({title:z.string().min(1).max(200),url:z.string().max(2000).url().refine(u=>u.startsWith('https://'))})).max(20)}).safeParse({description,documents:docs});
            if(!parsed.success)return invalid('description','documents');req={method:'PUT',path:`/kkw/admin/${key}/info`,body:parsed.data};break;
        }
        case 'request': case 'revise': {
            const parsed=z.object({title:z.string().min(1).max(200),kind:z.enum(['BODY','SUPPLEMENTARY']),commissionId:id,targetId:id,seats:z.number().int().min(1).max(1000)}).safeParse({title:text(fd,'title'),kind:text(fd,'kind'),commissionId:parseId(fd.get('commissionId')),targetId:parseId(fd.get('targetId')),seats:Number(text(fd,'seats'))});
            if(!parsed.success) return invalid('title','kind','commissionId','targetId','seats');
            const schedule=readSimpleSchedule(fd);if(!schedule)return invalid('schedule');
            const input={...parsed.data,schedule};
            if(op==='request') req={method:'POST',path:'/kkw/requests',body:input};
            else {const revision=Number(text(fd,'revision'));if(!id.safeParse(revision).success)return invalid('revision');req={method:'PUT',path:`/kkw/requests/${key}`,body:{revision,input}};}
            break;
        }
        case 'decision': {
            const revision=Number(text(fd,'revision'));const action=text(fd,'decision');const note=text(fd,'note');const reference=text(fd,'reference');
            if(!id.safeParse(revision).success || !['APPROVED','CORRECTION','REJECTED'].includes(action) || note.length>2000 || reference.length>200 || (action==='APPROVED'?!reference:!note)) return invalid('decision','reference','note');
            req={method:'POST',path:`/kkw/requests/${key}/decision`,body:{revision,action,note,reference}};break;
        }
    }
    const result=await apiCall(req,z.unknown()); if(!result.ok) return fail(result.error);
    revalidatePath('/wybory','layout'); revalidatePath('/wybory'); revalidatePath('/wybory/portal'); revalidatePath('/wybory/wnioski');
    if(key>0){revalidatePath(`/wybory/${key}`);revalidatePath(`/wybory/portal/${key}`);}
    return {ok:true};
}
