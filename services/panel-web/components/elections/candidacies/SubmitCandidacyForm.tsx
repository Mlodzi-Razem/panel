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
import ActionForm from "@/components/form/ActionForm";
import { SelectField } from "@/components/form/Fields";
import { submitCandidacyAction } from "@/app/actions/elections";
import { Card } from "@/components/page/Page";
import { PARITY_GROUPS, type ElectionQuestion, type ParityGroup } from "@/panel-api/elections/types";

export default function SubmitCandidacyForm({electionId, questions, memberId}: {
    electionId: number;
    questions: ElectionQuestion[];
    memberId: number;
}) {
    const t = useTranslations("elections.candidacies");

    const submit = async (formData: FormData) => {
        const questionId = Number(formData.get("questionId"));
        const parityGroup = formData.get("parityGroup");
        if (!Number.isFinite(questionId) || questionId <= 0 || !PARITY_GROUPS.some(g => g === parityGroup)) {
            return {
                ok: false as const,
                error: {status: 400, code: 'INVALID_VALUE', message: 'Invalid value', fields: ['parityGroup']},
            };
        }
        return submitCandidacyAction(electionId, {
            questionId,
            candidateMemberId: memberId,
            parityGroup: parityGroup as ParityGroup,
        });
    };

    return <Card title={t("submit.title")}>
        <ActionForm action={submit} submitLabel={t("submit.action")} resetOnSuccess>
            <SelectField name="questionId"
                         label={t("fields.question")}
                         required
                         options={questions.map(q => ({value: String(q.id), label: q.title}))}
                         defaultValue={questions.length === 1 ? String(questions[0]?.id) : undefined}
                         emptyLabel={questions.length === 1 ? undefined : ""}/>
            <SelectField name="parityGroup"
                         label={t("fields.parityGroup")}
                         required
                         options={PARITY_GROUPS.map(g => ({value: g, label: t(`parityGroups.${g}`)}))}
                         emptyLabel=""/>
        </ActionForm>
    </Card>;
}
