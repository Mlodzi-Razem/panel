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
import { CalendarBlankIcon } from "@phosphor-icons/react/ssr";
import { Card, Notice } from "@/components/page/Page";
import { EmptyState } from "@/components/ui/Blocks";
import { CalendarEvent, CalendarEvents } from "@/panel-api/start/start";
import styles from "./Start.module.scss";

function When({event}: { event: CalendarEvent }) {
    const format = useFormatter();

    if (event.startDate) {
        const start = new Date(`${event.startDate}T00:00:00Z`);
        // the end date of an all-day event is exclusive
        const last = event.endDate ? new Date(new Date(`${event.endDate}T00:00:00Z`).getTime() - 86_400_000) : start;
        const options = {dateStyle: 'medium', timeZone: 'UTC'} as const;
        return <time dateTime={event.startDate}>
            {last.getTime() > start.getTime()
                ? `${format.dateTime(start, options)} – ${format.dateTime(last, options)}`
                : format.dateTime(start, options)}
        </time>;
    }
    if (event.start) {
        return <time dateTime={event.start}>
            {format.dateTime(new Date(event.start), {dateStyle: 'medium', timeStyle: 'short', timeZone: 'Europe/Warsaw'})}
        </time>;
    }
    return null;
}

export default function EventsCard({events}: { events: CalendarEvents | null }) {
    const t = useTranslations('start');
    return <Card id="start-events" title={t('eventsTitle')}>
        {events === null || events.errorCode
            ? <Notice tone="warning" role="status">{t('eventsUnavailable')}</Notice>
            : events.mode === 'DISABLED'
                ? <EmptyState icon={<CalendarBlankIcon aria-hidden/>} title={t('eventsDisabled')}/>
                : events.events.length === 0
                    ? <EmptyState icon={<CalendarBlankIcon aria-hidden/>} title={t('eventsEmpty')}/>
                    : <ul className={styles.events}>
                        {events.events.map(e => <li key={e.id}>
                            <strong>{e.url
                                ? <a href={e.url} target="_blank" rel="noopener noreferrer">
                                    {e.title}<span className={styles.srOnly}> {t('opensInNewTab')}</span>
                                </a>
                                : e.title}</strong>
                            <small><When event={e}/>{e.location && <> · {e.location}</>}</small>
                        </li>)}
                    </ul>}
        {events?.mode === 'DEMO' && <small className={styles.demo}>{t('demoData')}</small>}
    </Card>;
}
