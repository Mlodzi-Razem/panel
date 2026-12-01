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

import { useTranslations } from "next-intl";
import { Card, DescriptionList, Muted } from "@/components/page/Page";
import Avatar from "@/components/ui/Avatar";
import { ProfileCard } from "@/panel-api/members/card";

/**
 * The member's business card (photo, functions, district and office, number, work address). The functions, the
 * title and the office follow from the register and the resolutions of the organs, so they are read-only here; the
 * Panel mirrors them into the Google profile.
 */
export default function ProfileCardView({card, own = false}: { card: ProfileCard; own?: boolean }) {
    const t = useTranslations('profileCard');

    return <Card id="profile-card" title={t('title')} hint={own ? t('hintOwn') : t('hintOther')}>
        <div style={{display: 'flex', gap: '1rem', alignItems: 'center', flexWrap: 'wrap', marginBottom: '1rem'}}>
            <Avatar name={card.displayName} image={card.photoUrl} size={72}/>
            <div>
                <strong>{card.displayName}</strong>
                {card.pronouns && <> <Muted>({card.pronouns})</Muted></>}
                <div>{card.title}</div>
                {card.district && <Muted>{card.district.name}</Muted>}
            </div>
        </div>
        <DescriptionList>
            <div>
                <dt>{t('functions')}</dt>
                <dd>
                    {card.functions.length === 0
                        ? <Muted>{t('noFunctions')}</Muted>
                        : <ul style={{margin: 0, paddingLeft: '1.2rem'}}>
                            {card.functions.map((f, i) => <li key={`${f.bodyId}-${i}`}>
                                {f.functionName}, {f.bodyName}
                            </li>)}
                        </ul>}
                    <div><Muted>{t('fromResolutions')}</Muted></div>
                </dd>
            </div>
            <div>
                <dt>{t('office')}</dt>
                <dd>
                    {card.office ? card.office.name : <Muted>{t('noOffice')}</Muted>}
                    <div><Muted>{t('fromResolutions')}</Muted></div>
                </dd>
            </div>
            {card.memberNumber && <div>
                <dt>{t('number')}</dt>
                <dd><code>{card.memberNumber}</code></dd>
            </div>}
            {card.email && <div>
                <dt>{t('email')}</dt>
                <dd>{card.email}</dd>
            </div>}
        </DescriptionList>
        <p><Muted>{t('noPhone')}</Muted></p>
    </Card>;
}
