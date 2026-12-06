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
import { useRouter } from "next/navigation";
import { useTranslations } from "next-intl";
import ActionButton from "@/components/form/ActionButton";
import ActionForm from "@/components/form/ActionForm";
import { CheckboxField } from "@/components/form/Fields";
import formStyles from "@/components/form/Form.module.scss";
import { appointTrusteesAction } from "@/app/actions/elections";
import { saveTrusteesFormAction } from "@/components/elections/trustees/actions";

export type CommissionMember = { memberId: number; name: string; chair: boolean; selected: boolean };

export default function TrusteesForm({electionId, members}: { electionId: number; members: CommissionMember[] }) {
    const t = useTranslations("elections.trustees.trustees");
    const router = useRouter();

    return <ActionForm action={saveTrusteesFormAction.bind(null, electionId)}
                       submitLabel={t("save")}
                       successMessage={t("saved")}
                       ariaLabel={t("title")}
                       extraButtons={<ActionButton action={() => appointTrusteesAction(electionId)}
                                                   label={t("appoint")}
                                                   confirmMessage={t("appointConfirm")}
                                                   onSuccess={() => router.refresh()}/>}>
        <fieldset className={formStyles.field}>
            <legend className={formStyles.label}>{t("selectLegend")}</legend>
            {members.map(member => <CheckboxField key={member.memberId}
                                                  name="memberIds"
                                                  value={String(member.memberId)}
                                                  defaultChecked={member.selected}
                                                  label={member.chair ? `${member.name} (${t("chair")})` : member.name}/>)}
        </fieldset>
    </ActionForm>;
}
