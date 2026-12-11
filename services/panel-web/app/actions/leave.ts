'use server';
import * as z from 'zod';
import {revalidatePath} from 'next/cache';
import {apiCall} from '@/panel-api/members/client';
import {denyUnlessSignedIn,fail,invalid,text} from './common';
import type {ActionResult} from '@/panel-api/members/types';
export async function leaveAction(id:number,operation:'add'|'cancel',fd:FormData):Promise<ActionResult>{
    const denied=await denyUnlessSignedIn();if(denied)return denied;
    if(!Number.isSafeInteger(id)||id<1||!['add','cancel'].includes(operation))return invalid('id');
    const period=Number(text(fd,'periodId'));
    const start=text(fd,'start'),end=text(fd,'end');
    if(operation==='add'&&(!/^\d{4}-\d{2}-\d{2}$/.test(start)||!/^\d{4}-\d{2}-\d{2}$/.test(end)||end<start))return invalid('start','end');
    if(operation==='cancel'&&(!Number.isSafeInteger(period)||period<1))return invalid('periodId');
    const res=await apiCall(operation==='add'?{method:'POST',path:`/bodies/${id}/leave`,body:{start,end}}:{method:'DELETE',path:`/bodies/${id}/leave/${period}`},z.unknown());
    if(!res.ok)return fail(res.error);revalidatePath(`/bodies/${id}/urlopy`);return {ok:true};
}
