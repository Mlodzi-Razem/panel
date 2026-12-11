'use client';
import ActionForm from '@/components/form/ActionForm';
import {TextField} from '@/components/form/Fields';
import {leaveAction} from '@/app/actions/leave';
export function LeaveForm({id}:{id:number}){return <ActionForm action={fd=>leaveAction(id,'add',fd)} submitLabel="Zapisz urlop" resetOnSuccess successMessage="Zapisano urlop."><TextField name="start" label="Od (włącznie)" type="date" required/><TextField name="end" label="Do (włącznie)" type="date" required/></ActionForm>;}
export function CancelLeave({id,period}:{id:number;period:number}){return <ActionForm action={fd=>{if(!window.confirm('Anulować ten wpis urlopowy?'))return Promise.resolve({ok:false,error:{status:400,code:'CANCELLED',message:'Anulowano'}});return leaveAction(id,'cancel',fd);}} submitLabel="Anuluj wpis"><input type="hidden" name="periodId" value={period}/></ActionForm>;}
