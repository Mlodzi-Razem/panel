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

import React, { useState, useTransition } from "react";
import { useTranslations } from "next-intl";
import Button from "@/components/button/Button";
import ActionForm, { ErrorStatus } from "@/components/form/ActionForm";
import { SelectField } from "@/components/form/Fields";
import { CandidateHit, searchCandidatesAction } from "@/components/elections/candidacies/actions";
import { submitCandidacyAction } from "@/app/actions/elections";
import { Card } from "@/components/page/Page";
import { PARITY_GROUPS, type ElectionQuestion, type ParityGroup } from "@/panel-api/elections/types";
import type { ApiError } from "@/panel-api/members/types";
import styles from "@/components/form/Form.module.scss";

export default function SubmitCandidacyForm({electionId, questions, memberId}: {
    electionId: number;
    questions: ElectionQuestion[];
    memberId: number;
}) {
    const t = useTranslations("elections.candidacies");
    const [query, setQuery] = useState("");
    const [hits, setHits] = useState<CandidateHit[]>([]);
    const [chosen, setChosen] = useState<CandidateHit | null>(null);
    const [error, setError] = useState<ApiError | null>(null);
    const [pending, startTransition] = useTransition();

    const search = () => startTransition(async () => {
        const result = await searchCandidatesAction(query);
        if (result.ok) {
            setError(null);
            setHits(result.data ?? []);
        } else {
            setError(result.error);
        }
    });

    const choose = (hit: CandidateHit) => {
        setChosen(hit);
        setHits([]);
        setQuery("");
    };

    const submit = async (formData: FormData) => {
        const questionId = Number(formData.get("questionId"));
        const parityGroup = formData.get("parityGroup");
        if (!chosen || !Number.isFinite(questionId) || questionId <= 0 || !PARITY_GROUPS.some(g => g === parityGroup)) {
            return {
                ok: false as const,
                error: {status: 400, code: 'INVALID_VALUE', message: 'Invalid value', fields: ['candidateMemberId']},
            };
        }
        const outcome = await submitCandidacyAction(electionId, {
            questionId,
            candidateMemberId: chosen.id,
            parityGroup: parityGroup as ParityGroup,
        });
        if (outcome.ok) {
            setChosen(null);
        }
        return outcome;
    };

    return <Card title={t("submit.title")}>
        <ActionForm action={submit} submitLabel={t("submit.action")} resetOnSuccess>
            <SelectField name="questionId"
                         label={t("fields.question")}
                         required
                         options={questions.map(q => ({value: String(q.id), label: q.title}))}
                         defaultValue={questions.length === 1 ? String(questions[0]?.id) : undefined}
                         emptyLabel={questions.length === 1 ? undefined : ""}/>
            <div className={styles.field}>
                <span className={styles.label}>{t("fields.candidate")}</span>
                {chosen && <p><strong>{chosen.name}</strong></p>}
                <div className={styles.buttons}>
                    <input className={styles.input}
                           type="search"
                           value={query}
                           aria-label={t("fields.search")}
                           placeholder={t("fields.search")}
                           onChange={e => setQuery(e.target.value)}
                           onKeyDown={e => {
                               if (e.key === 'Enter') {
                                   e.preventDefault();
                                   search();
                               }
                           }}/>
                    <Button variant="outline" onClick={search} disabled={pending || query.trim().length < 2}>
                        {t("submit.search")}
                    </Button>
                    <Button variant="ghost" onClick={() => choose({id: memberId, name: t("submit.self")})}>
                        {t("submit.self")}
                    </Button>
                </div>
                {hits.length > 0 && <ul>
                    {hits.map(hit => <li key={hit.id}>
                        <Button variant="ghost" onClick={() => choose(hit)}>{hit.name}</Button>
                    </li>)}
                </ul>}
                {error && <ErrorStatus error={error}/>}
            </div>
            <SelectField name="parityGroup"
                         label={t("fields.parityGroup")}
                         required
                         options={PARITY_GROUPS.map(g => ({value: g, label: t(`parityGroups.${g}`)}))}
                         emptyLabel=""/>
        </ActionForm>
    </Card>;
}
