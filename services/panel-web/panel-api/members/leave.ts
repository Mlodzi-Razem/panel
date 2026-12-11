import * as z from 'zod';
import {apiCall} from './client';
const schema=z.object({bodyName:z.string(),ownId:z.number(),year:z.number(),people:z.array(z.object({id:z.number(),name:z.string(),away:z.boolean()})),periods:z.array(z.object({id:z.number(),memberId:z.number(),start:z.string(),end:z.string()}))});
export const getLeave=(id:number,year:number)=>apiCall({method:'GET',path:`/bodies/${id}/leave`,query:{year}},schema);
