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
import { Card,LinkButton,Notice,Page } from '@/components/page/Page';
import ApiErrorNotice from '@/components/members/ApiErrorNotice';
import { getPortal,getKkwAccess } from '@/panel-api/elections/workflow';
import { requireMe } from '@/panel-api/members/requireMe';
import { dateTime,stateLabels } from '@/components/elections/format';
import styles from '@/components/elections/Elections.module.scss';
export default async function Portal(){
    if(!await requireMe())return null;
    const [result,access]=await Promise.all([getPortal(),getKkwAccess()]);
    return <Page title="Portal wyborczy" subtitle="Wybory, kandydatury, latarniki i wyniki" actions={<>{access.ok&&(access.data.canSubmitRequest||access.data.read)&&<LinkButton href="/wybory/wnioski">Wnioski</LinkButton>}{access.ok&&access.data.read&&<LinkButton href="/wybory">Panel komisji</LinkButton>}</>}>
        {!result.ok?<ApiErrorNotice error={result.error}/>:<>{!result.data.length&&<Notice>Nie ogłoszono jeszcze wyborów.</Notice>}{[{title:'Aktualne wybory',archive:false},{title:'Archiwum',archive:true}].map(section=><Card key={section.title} title={section.title}>{result.data.filter(e=>['RESULT_PUBLISHED','CANCELLED'].includes(e.state)===section.archive).map(e=><div className={styles.subcard} key={e.id}><h3>{e.title}</h3><span>{stateLabels[e.state]}</span><p>{e.targetName??'Organ do ustalenia'} {e.districtName?`· ${e.districtName}`:''}</p><p>{e.decisionReference} · Głosowanie: {dateTime(e.schedule.votingOpenAt)}</p><div className={styles.portalActions}>{e.canApply&&<span className={styles.openEnrollment}>Nabór otwarty dla Ciebie</span>}<LinkButton href={`/wybory/portal/${e.id}`}>Otwórz wybory</LinkButton></div></div>)}</Card>)}</>}
    </Page>;
}
