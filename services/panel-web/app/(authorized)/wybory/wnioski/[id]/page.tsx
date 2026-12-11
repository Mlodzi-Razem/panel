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
import { notFound } from 'next/navigation';
import { Card,Page,Notice } from '@/components/page/Page';
import ApiErrorNotice from '@/components/members/ApiErrorNotice';
import { getRequestHistory } from '@/panel-api/elections/workflow';
import { requireMe } from '@/panel-api/members/requireMe';
import { dateTime } from '@/components/elections/format';
import styles from "@/components/elections/Elections.module.scss";
const labels:Record<string,string>={SUBMITTED:'Złożono',RESUBMITTED:'Poprawiono',APPROVED:'Zatwierdzono',REJECTED:'Odrzucono',CORRECTION:'Do uzupełnienia'};
export default async function History({params}:{params:Promise<{id:string}>}){if(!await requireMe())return null;const id=Number((await params).id);if(!Number.isSafeInteger(id)||id<1)notFound();const result=await getRequestHistory(id);return <Page title="Historia wniosku" backHref="/wybory/wnioski" backLabel="Wnioski"><Card>{!result.ok?<ApiErrorNotice error={result.error}/>:result.data.length?<ol className={styles.historyList}>{result.data.map((h,i)=><li className={styles.historyItem} key={i}><div className={styles.historyHead}><strong>{labels[h.action]??h.action}</strong><time dateTime={h.createdAt}>{dateTime(h.createdAt)}</time></div></li>)}</ol>:<Notice>Brak zdarzeń.</Notice>}</Card></Page>;}
