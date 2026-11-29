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

import React from "react";
import { useTranslations } from "next-intl";
import { BuildingsIcon } from "@phosphor-icons/react/ssr";
import MemberTypeName from "@/components/bodies/MemberTypeName";
import { Badge, Card } from "@/components/page/Page";
import { EmptyState } from "@/components/ui/Blocks";
import { BodyFunction } from "@/panel-api/members/types";
import styles from "./Start.module.scss";

export default function Welcome({district, functions}: { district?: string | null; functions: BodyFunction[] }) {
    const t = useTranslations('start');
    return <Card id="start-welcome" title={t('welcomeTitle')}>
        <div className={styles.welcome}>
            <p>{district ? t('district', {name: district}) : t('noDistrict')}</p>
            {functions.length === 0
                ? <EmptyState icon={<BuildingsIcon aria-hidden/>} title={t('noFunctions')}/>
                : <ul className={styles.chips} aria-label={t('functions')}>
                    {functions.map(f => <li key={f.membershipId}>
                        <Badge tone="brand">
                            {f.bodyName}: <MemberTypeName code={f.memberTypeCode} name={f.memberTypeName}/>
                        </Badge>
                    </li>)}
                </ul>}
        </div>
    </Card>;
}
