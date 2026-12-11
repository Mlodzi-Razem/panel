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
import * as z from 'zod';
import { apiCall } from '@/panel-api/members/client';
import { kinds, states, scheduleSchema, questionSchema } from './types';
const id = z.number().int().positive();
const str = z.string().nullish();
const option = z.object({id, name:z.string(),kind:z.string().nullish()});
export const optionsSchema = z.object({targets:z.array(option),commissions:z.array(option)});
export const requestSchema = z.object({id,requesterId:id,requesterName:z.string().optional(),commissionId:id,targetId:id,title:z.string(),kind:z.enum(kinds),seats:z.number(),rationale:z.string(),schedule:scheduleSchema,status:z.enum(['PENDING','CORRECTION','REJECTED','APPROVED']),revision:z.number(),note:str,electionId:id.nullish(),createdAt:z.string(),canManage:z.boolean()});
const lantern = z.object({id,candidacyId:id,content:z.string(),status:z.string(),createdAt:z.string(),note:str,graphic:str});
const contact = z.object({memberId:id,name:z.string(),email:str});
const publicElection = z.object({id,title:z.string(),kind:z.enum(kinds),decisionReference:z.string(),state:z.enum(states),schedule:scheduleSchema,targetName:str,districtName:str,canApply:z.boolean(),requester:contact.nullish(),applicationStatus:z.string().optional()});
const info=z.object({description:z.string(),documents:z.array(z.object({title:z.string(),url:z.string()}))});
const portalDetail = z.object({election:publicElection,questions:z.array(questionSchema),candidates:z.array(z.object({candidacyId:id,name:z.string(),questionId:id,lantern:str,graphic:str,memberNumber:str,parityGroup:z.enum(['FEMALE','NON_FEMALE']).nullish(),pendingLantern:z.boolean().optional()})),own:z.array(z.object({id,questionId:id,consent:z.boolean(),decision:str,reason:str,withdrawn:z.boolean(),versions:z.array(lantern),parityGroup:z.enum(['FEMALE','NON_FEMALE']).nullish()})),contacts:z.array(contact),results:z.array(z.object({name:z.string(),votes:z.number(),outcome:z.string(),votesFor:z.number().nullish(),votesAgainst:z.number().nullish(),votesAbstain:z.number().nullish()})),canEditLantern:z.boolean(),canWithdraw:z.boolean(),info});
const admin = z.object({lanterns:z.array(lantern),contacts:z.array(contact),available:z.array(contact),linkedRequest:requestSchema.nullish(),info,requester:contact.nullish(),lanternReviewOpen:z.boolean(),canManageLanterns:z.boolean()});
export type KkwRequest = z.infer<typeof requestSchema>;
export type KkwOptions = z.infer<typeof optionsSchema>;
export type KkwAdmin = z.infer<typeof admin>;
export const getPortal = () => apiCall({method:'GET',path:'/kkw/portal'},z.array(publicElection));
export const getPortalDetail = (id:number) => apiCall({method:'GET',path:`/kkw/portal/${id}`},portalDetail);
export const getKkwAdmin = (id:number) => apiCall({method:'GET',path:`/kkw/admin/${id}`},admin);
export const getKkwOptions = () => apiCall({method:'GET',path:'/kkw/options'},optionsSchema);
export const getKkwRequests = () => apiCall({method:'GET',path:'/kkw/requests'},z.array(requestSchema));
export const getRequestHistory = (id:number) => apiCall({method:'GET',path:`/kkw/requests/${id}/history`},z.array(z.object({action:z.string(),createdAt:z.string()})));

export const getKkwAccess=()=>apiCall({method:'GET',path:'/kkw/access'},z.object({read:z.boolean(),manage:z.boolean(),canSubmitRequest:z.boolean()}));
