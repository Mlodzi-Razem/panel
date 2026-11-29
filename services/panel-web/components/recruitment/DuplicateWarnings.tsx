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
import Link from "next/link";
import { useTranslations } from "next-intl";
import { Notice } from "@/components/page/Page";
import { DuplicateWarning } from "@/panel-api/members/recruitment";

/**
 * Soft hints about the candidate's e-mail address (never a block). Back office only: the API serves them to
 * RECRUITMENT_READ viewers and the member reference only to those who may read members.
 */
export default function DuplicateWarnings({warnings}: { warnings: DuplicateWarning[] }) {
    const t = useTranslations("recruitment");

    if (warnings.length === 0) {
        return null;
    }

    return <Notice tone="warning" role="status">
        <p><strong>{t("duplicateTitle")}</strong></p>
        <ul>
            {warnings.map((warning, index) => <li key={`${warning.kind}-${index}`}>
                {t(`duplicateKinds.${warning.kind}`, {district: warning.districtName ?? ""})}
                {warning.memberRef && <>
                    {" "}
                    <Link href={`/members/${warning.memberRef.id}`}>
                        {t("duplicateMemberLink", {number: warning.memberRef.memberNumber ?? warning.memberRef.id})}
                    </Link>
                </>}
            </li>)}
        </ul>
        <p>{t("duplicateHint")}</p>
    </Notice>;
}
