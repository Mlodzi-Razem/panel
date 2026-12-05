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
import { getTranslations } from "next-intl/server";
import { ArrowSquareOutIcon } from "@phosphor-icons/react/ssr";
import styles from "@/components/community/Kawiarnia.module.scss";
import { CommunityTab, getCommunityFeed } from "@/panel-api/community/community";

export default async function KawiarniaSpaceLink({tab}: { tab: CommunityTab }) {
    const result = await getCommunityFeed(tab);
    if (!result.ok || !result.data.spaceUrl) {
        return null;
    }
    const t = await getTranslations('kawiarnia');
    return <a href={result.data.spaceUrl} target="_blank" rel="noopener noreferrer">
        <ArrowSquareOutIcon aria-hidden/> {t('openInChat')}
        <span className={styles.srOnly}> {t('opensInNewTab')}</span>
    </a>;
}
