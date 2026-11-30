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

"use client";

import React from "react";
import { useTranslations } from "next-intl";
import { setKindArchivedAction } from "@/app/actions/organs";
import ActionButton from "@/components/form/ActionButton";
import { Notice } from "@/components/page/Page";
import { KindSummary } from "@/panel-api/organs/types";

/** Archive or restore of a kind that does not follow from the statute; the reason it cannot be archived is said in words. */
export default function KindArchive({kind, blocker}: { kind: KindSummary; blocker: string | null }) {
    const t = useTranslations('organs');

    if (kind.archived) {
        return <ActionButton action={() => setKindArchivedAction(kind.id, false)} label={t('archive.restore')}
                             variant="outline"/>;
    }

    if (blocker) {
        return <Notice tone="neutral">{t(`archive.blocker.${blocker === 'STATUTORY' ? 'STATUTORY' : 'IN_USE'}`)}</Notice>;
    }

    return <div>
        <p>{t('archive.hint')}</p>
        <ActionButton action={() => setKindArchivedAction(kind.id, true)} label={t('archive.archive')}
                      variant="danger" confirmMessage={t('archive.confirm', {name: kind.name})}/>
    </div>;
}
