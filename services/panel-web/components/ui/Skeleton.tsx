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
import styles from "./Skeleton.module.scss";

/** A shimmering placeholder block; decorative, so hidden from assistive technology. */
export function Bone({width = '100%', height = '1rem'}: { width?: string; height?: string }) {
    return <span className={styles.block} style={{width, height}} aria-hidden/>;
}

function Card({lines = 3, title = true}: { lines?: number; title?: boolean }) {
    return <div className={styles.card}>
        {title && <Bone width="40%" height="1.25rem"/>}
        {Array.from({length: lines}, (_, i) => <Bone key={i} width={i === lines - 1 ? '65%' : '100%'}/>)}
    </div>;
}

/** Wrapper of a loading screen: announces "loading" once, the rest is decoration. */
function Frame({children}: React.PropsWithChildren<object>) {
    const t = useTranslations('suspense');
    return <main className={styles.page} aria-busy="true">
        <p role="status" className={styles.srOnly}>{t('loading')}</p>
        {children}
    </main>;
}

/** Start: crimson welcome section with tiles, then two columns of cards. */
export function StartSkeleton() {
    return <Frame>
        <div className={styles.hero}>
            <Bone width="30%" height="0.875rem"/>
            <Bone width="45%" height="2rem"/>
            <Bone width="25%" height="1rem"/>
            <div className={styles.tiles}>
                {Array.from({length: 8}, (_, i) => <Bone key={i} height="3.5rem"/>)}
            </div>
        </div>
        <div className={styles.columns}>
            <div className={styles.column}><Card lines={4}/><Card lines={5}/></div>
            <div className={styles.column}><Card lines={3}/><Card lines={3}/></div>
        </div>
    </Frame>;
}

/** Kawiarnia: violet header with tabs, a column of threads and a side column. */
export function CommunitySkeleton() {
    return <Frame>
        <div className={`${styles.hero} ${styles.violet}`}>
            <Bone width="35%" height="1.75rem"/>
            <Bone width="55%"/>
            <Bone width="45%" height="2.75rem"/>
        </div>
        <div className={styles.columns}>
            <div className={styles.column}><Card lines={3} title={false}/><Card lines={3} title={false}/><Card lines={3} title={false}/></div>
            <div className={styles.column}><Card lines={3}/><Card lines={2}/></div>
        </div>
    </Frame>;
}

/** A page with a heading and a table-like card (Rekrutacja, Kokpit). */
export function ListSkeleton({rows = 6}: { rows?: number }) {
    return <Frame>
        <div style={{display: 'flex', flexDirection: 'column', gap: '0.5rem'}}>
            <Bone width="30%" height="2rem"/>
            <Bone width="50%"/>
        </div>
        <div className={styles.card}>
            {Array.from({length: rows}, (_, i) => <Bone key={i} height="2.5rem"/>)}
        </div>
    </Frame>;
}

/** Cockpit: tiles of statistics and two wide chart cards. */
export function CockpitSkeleton() {
    return <Frame>
        <div style={{display: 'flex', flexDirection: 'column', gap: '0.5rem'}}>
            <Bone width="30%" height="2rem"/>
            <Bone width="45%"/>
        </div>
        <div className={styles.tiles}>
            {Array.from({length: 4}, (_, i) => <Bone key={i} height="5.5rem"/>)}
        </div>
        <div className={styles.columns}>
            <Card lines={6}/>
            <Card lines={6}/>
        </div>
    </Frame>;
}
