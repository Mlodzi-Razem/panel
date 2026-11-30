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

import { notFound } from "next/navigation";
import { getTranslations } from "next-intl/server";
import { UsersThreeIcon } from "@phosphor-icons/react/ssr";
import { updateBodyAction } from "@/app/actions/bodies";
import AssignFunctionForm from "@/components/bodies/AssignFunctionForm";
import LinkedResourcesPanel from "@/components/bodies/LinkedResourcesPanel";
import SyncPanel from "@/components/bodies/SyncPanel";
import { KindBadge } from "@/components/bodies/BodyViews";
import DeleteBodyButton from "@/components/bodies/DeleteBodyButton";
import EndMembershipForm from "@/components/bodies/EndMembershipForm";
import MemberTypeName from "@/components/bodies/MemberTypeName";
import RowAction from "@/components/bodies/RowAction";
import VoidMembershipForm from "@/components/bodies/VoidMembershipForm";
import EditCard from "@/components/form/EditCard";
import { TextField } from "@/components/form/Fields";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import { FormattedDate } from "@/components/members/format";
import { Badge, Card, DescriptionList, Notice, Page, TableWrap } from "@/components/page/Page";
import { EmptyState, NameCell, RecordHeader } from "@/components/ui/Blocks";
import { getBody } from "@/panel-api/members/bodies";
import { getBodyResources, getSyncStatus } from "@/panel-api/members/bodyComposition";
import { requireMe } from "@/panel-api/members/requireMe";

export default async function BodyPage({params}: { params: Promise<{ id: string }> }) {
    const me = await requireMe();
    if (!me) {
        return null;
    }

    const {id: rawId} = await params;
    if (!/^\d+$/.test(rawId)) {
        notFound();
    }
    const id = Number(rawId);

    const t = await getTranslations('bodies');
    const result = await getBody(id);
    if (!result.ok) {
        if (result.error.status === 404) {
            notFound();
        }
        return <Page title={t('title')} backHref="/bodies" backLabel={t('title')}>
            <ApiErrorNotice error={result.error}/>
        </Page>;
    }

    const {body, composition, memberTypes, advisories, access} = result.data;
    // details, deletion and the correction of a mistaken entry stay with BODIES_MANAGE; the composition itself
    // is edited by everyone whose BODY_COMPOSITION_MANAGE reaches this organ
    const canManage = access.canManageBodies;
    const canEdit = access.canManageComposition;
    const canSeeResources = canEdit || access.canManageLinkedResources;
    const [resources, sync] = canSeeResources
        ? await Promise.all([getBodyResources(id), canEdit ? getSyncStatus(id) : Promise.resolve(null)])
        : [null, null];
    const tc = await getTranslations('bodyComposition');

    const header = <RecordHeader name={body.name}
                                 badges={<KindBadge kind={body.kind}/>}
                                 subtitle={body.email ? <a href={`mailto:${body.email}`}>{body.email}</a> : undefined}
                                 facts={[
                                     ...(body.templateName ? [{label: t('template'), value: body.templateName}] : []),
                                     {label: t('membersCount'), value: composition.length},
                                 ]}/>;

    return <Page title={body.name}
                 backHref={body.parentBodyId ? `/bodies?district=${body.parentBodyId}` : '/bodies'}
                 backLabel={t('title')}
                 header={header}>
        {canManage
            ? <EditCard id="body-details"
                        title={t('detailsTitle')}
                        action={updateBodyAction.bind(null, id)}
                        successMessage={t('bodySaved')}
                        readView={<DescriptionList>
                            <div><dt>{t('name')}</dt><dd>{body.name}</dd></div>
                            <div><dt>{t('email')}</dt><dd>{body.email ?? '—'}</dd></div>
                            {body.templateName && <div><dt>{t('template')}</dt><dd>{body.templateName}</dd></div>}
                        </DescriptionList>}>
                <TextField name="name" label={t('name')} required defaultValue={body.name} maxLength={200}/>
                <TextField name="email" label={t('email')} type="email" defaultValue={body.email ?? ''} maxLength={200}/>
            </EditCard>
            : null}

        <Card id="composition" title={tc('title')} hint={canEdit ? tc('hint') : undefined}>
            {advisories.map(advisory => <Notice key={advisory.code} tone="warning">
                {t.has(`advisories.${advisory.code}`)
                    ? t(`advisories.${advisory.code}`, {current: advisory.current, expected: advisory.expected ?? ''})
                    : advisory.message}
            </Notice>)}
            {composition.length === 0
                ? <EmptyState icon={<UsersThreeIcon aria-hidden/>} title={t('noComposition')}/>
                : <TableWrap>
                    <thead>
                        <tr>
                            <th scope="col">{t('member')}</th>
                            <th scope="col">{t('role')}</th>
                            <th scope="col">{t('validFrom')}</th>
                            <th scope="col">{t('validTo')}</th>
                            {canEdit && <th scope="col">{t('membershipActions')}</th>}
                        </tr>
                    </thead>
                    <tbody>
                        {composition.map(entry => <tr key={entry.membershipId}>
                            <td>
                                <NameCell name={entry.memberName}
                                          href={me.canSeeMembers ? `/members/${entry.memberId}` : undefined}/>
                            </td>
                            <td><Badge tone="brand">
                                <MemberTypeName code={entry.memberTypeCode} name={entry.memberTypeName}/>
                            </Badge></td>
                            <td><FormattedDate value={entry.validFrom}/></td>
                            <td>{entry.validTo ? <FormattedDate value={entry.validTo}/> : t('ongoing')}</td>
                            {canEdit && <td>
                                <RowAction label={t('endMembership')} lazy>
                                    <EndMembershipForm bodyId={id}
                                                       membershipId={entry.membershipId}
                                                       memberName={entry.memberName}
                                                       memberTypeId={entry.memberTypeId}/>
                                </RowAction>
                                {canManage && <RowAction label={t('voidMembership')}>
                                    <VoidMembershipForm bodyId={id}
                                                        membershipId={entry.membershipId}
                                                        memberName={entry.memberName}/>
                                </RowAction>}
                            </td>}
                        </tr>)}
                    </tbody>
                </TableWrap>}
        </Card>

        {canEdit && <Card id="assign" title={tc('addTitle')} hint={tc('addHint')}>
            {memberTypes.length === 0
                ? <p>{tc('noRoles')}</p>
                : <AssignFunctionForm bodyId={id} bodyKind={body.kind} memberTypes={memberTypes}/>}
        </Card>}

        {resources && (resources.ok
            ? <Card id="resources" title={tc('resources.title')} hint={tc('resources.hint')}>
                <LinkedResourcesPanel bodyId={id} resources={resources.data} canManage={access.canManageLinkedResources}/>
            </Card>
            : <ApiErrorNotice error={resources.error}/>)}

        {sync && (sync.ok
            ? <Card id="sync" title={tc('sync.title')} hint={tc('sync.hint')}>
                <SyncPanel bodyId={id} initial={sync.data}/>
            </Card>
            : <ApiErrorNotice error={sync.error}/>)}

        {/* A seeded organ never shows the action — the panel's catalogue is not editable here. */}
        {canManage && !body.seeded && <Card id="hazard"
                                            title={t('hazardTitle')}
                                            hint={t('hazardHint')}>
            <DeleteBodyButton id={id} name={body.name}/>
        </Card>}
    </Page>;
}
