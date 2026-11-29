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
import { MegaphoneIcon } from "@phosphor-icons/react/ssr";
import { withdrawAnnouncementAction } from "@/app/actions/start";
import ActionButton from "@/components/form/ActionButton";
import { FormattedDate } from "@/components/members/format";
import { Badge, Card } from "@/components/page/Page";
import { EmptyState } from "@/components/ui/Blocks";
import AnnouncementComposer from "@/components/start/AnnouncementComposer";
import { Announcements } from "@/panel-api/start/start";
import styles from "./Start.module.scss";

export default function AnnouncementsCard({news}: { news: Announcements }) {
    const t = useTranslations('start');
    const manageable = new Set(news.publishableBodies.map(b => b.id));

    return <Card id="start-news" title={t('newsTitle')} hint={t('newsHint')}>
        {news.items.length === 0
            ? <EmptyState icon={<MegaphoneIcon aria-hidden/>} title={t('newsEmpty')}/>
            : <ul className={styles.news}>
                {news.items.map(item => <li key={item.id}>
                    <div className={styles.newsHead}>
                        <strong>{item.title}</strong>
                        {item.urgent && <Badge tone="danger">{t('urgent')}</Badge>}
                    </div>
                    {item.content && <p>{item.content}</p>}
                    <small className={styles.meta}>
                        <Badge tone="brand">{item.bodyName}</Badge>
                        <span>{item.authorLabel}</span>
                        <FormattedDate value={item.publishedAt}/>
                        {item.linkUrl && <a href={item.linkUrl} target="_blank" rel="noopener noreferrer">
                            {t('readMore')}<span className={styles.srOnly}> {t('opensInNewTab')}</span>
                        </a>}
                    </small>
                    {manageable.has(item.bodyId) && <ActionButton
                        action={() => withdrawAnnouncementAction(item.id)}
                        label={t('withdraw')}
                        ariaLabel={t('withdrawFor', {title: item.title})}
                        variant="ghost"
                        confirmMessage={t('withdrawConfirm')}/>}
                </li>)}
            </ul>}
        {news.publishableBodies.length > 0 && <AnnouncementComposer bodies={news.publishableBodies}/>}
    </Card>;
}
