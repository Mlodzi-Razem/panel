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
import { WarningIcon } from "@phosphor-icons/react/ssr";
import { FormattedDate } from "@/components/members/format";
import { Notice } from "@/components/page/Page";
import { Announcement } from "@/panel-api/start/start";
import styles from "./Start.module.scss";

export default function UrgentBanner({announcement}: { announcement: Announcement }) {
    const t = useTranslations('start');
    return <Notice tone="danger" role="status">
        <div className={styles.urgent}>
            <WarningIcon aria-hidden weight="fill"/>
            <div>
                <strong>{t('urgent')}: {announcement.title}</strong>
                {announcement.content && <p>{announcement.content}</p>}
                <small>
                    {announcement.bodyName}
                    {announcement.urgentUntil && <> · {t('urgentUntil')} <FormattedDate value={announcement.urgentUntil}/></>}
                    {announcement.linkUrl && <> · <a href={announcement.linkUrl} target="_blank" rel="noopener noreferrer">
                        {t('readMore')}<span className={styles.srOnly}> {t('opensInNewTab')}</span>
                    </a></>}
                </small>
            </div>
        </div>
    </Notice>;
}
