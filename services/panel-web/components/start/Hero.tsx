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
import { useFormatter, useTranslations } from "next-intl";
import MemberTypeName from "@/components/bodies/MemberTypeName";
import { BodyFunction } from "@/panel-api/members/types";
import styles from "./Start.module.scss";

/** The crimson welcome section of Start: date, greeting, district and functions, with the quick-link tiles inside. */
export default function Hero({name, district, functions, now, children}: React.PropsWithChildren<{
    name: string;
    district?: string | null;
    functions: BodyFunction[];
    now: string;
}>) {
    const t = useTranslations('start');
    const format = useFormatter();
    const date = new Date(now);

    return <section className={styles.hero} aria-labelledby="start-hero-title">
        <div className={styles.heroHead}>
            <p className={styles.heroDate}>
                <time dateTime={now.slice(0, 10)}>
                    {format.dateTime(date, {dateStyle: 'full', timeZone: 'Europe/Warsaw'})}
                </time>
            </p>
            <h1 id="start-hero-title" className={styles.heroTitle}>
                {name ? t('heroGreeting', {name}) : t('heroGreetingAnonymous')}
            </h1>
            <p className={styles.heroSub}>{district ? t('district', {name: district}) : t('noDistrict')}</p>
            {functions.length > 0 && <ul className={styles.chips} aria-label={t('functions')}>
                {functions.map(f => <li key={f.membershipId} className={styles.heroChip}>
                    {f.bodyName}: <MemberTypeName code={f.memberTypeCode} name={f.memberTypeName}/>
                </li>)}
            </ul>}
        </div>
        {children}
    </section>;
}
