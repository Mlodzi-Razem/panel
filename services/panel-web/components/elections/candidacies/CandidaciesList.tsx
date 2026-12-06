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
import ActionButton from "@/components/form/ActionButton";
import ActionForm from "@/components/form/ActionForm";
import { SelectField, TextAreaField, TextField } from "@/components/form/Fields";
import { FormattedDate } from "@/components/members/format";
import { Badge, TableWrap } from "@/components/page/Page";
import { consentCandidacyAction, verifyCandidacyAction } from "@/app/actions/elections";
import {
    VERIFICATION_DECISIONS,
    type Candidacy,
    type CandidacyWarning,
    type VerificationDecision,
} from "@/panel-api/elections/types";

function Warning({warning}: { warning: CandidacyWarning }) {
    const t = useTranslations("elections.candidacies");
    const label = t.has(`warnings.${warning.code}`) ? t(`warnings.${warning.code}`) : warning.code;
    return <Badge tone="warning">{warning.bodyName ? `${label}: ${warning.bodyName}` : label}</Badge>;
}

function VerificationForm({electionId, candidacy}: { electionId: number; candidacy: Candidacy }) {
    const t = useTranslations("elections.candidacies");
    const tc = useTranslations("elections");
    const action = (formData: FormData) => {
        const decision = formData.get("decision") as VerificationDecision;
        const reason = String(formData.get("reason") ?? "").trim();
        return verifyCandidacyAction(electionId, candidacy.id, {
            decision,
            decisionReference: String(formData.get("decisionReference") ?? "").trim(),
            reason: reason || undefined,
        });
    };
    return <ActionForm action={action} submitLabel={t("verification.action")} ariaLabel={t("verification.action")}>
        <SelectField name="decision"
                     label={t("verification.decision")}
                     required
                     emptyLabel=""
                     options={VERIFICATION_DECISIONS.map(d => ({value: d, label: t(`decisions.${d}`)}))}/>
        <TextField name="decisionReference" label={tc("fields.decisionReference")} required maxLength={200}/>
        <TextAreaField name="reason" label={tc("fields.reason")} maxLength={500}/>
    </ActionForm>;
}

export default function CandidaciesList({electionId, candidacies, questions, memberId, canManage, verifying}: {
    electionId: number;
    candidacies: Candidacy[];
    questions: { id: number; title: string }[];
    memberId: number;
    canManage: boolean;
    verifying: boolean;
}) {
    const t = useTranslations("elections.candidacies");
    const tc = useTranslations("elections");

    return <>
        {questions.map(question => {
            const rows = candidacies.filter(c => c.questionId === question.id);
            return <section key={question.id}>
                <h3>{question.title}</h3>
                {rows.length === 0
                    ? <p>{t("empty")}</p>
                    : <TableWrap>
                        <thead>
                            <tr>
                                <th scope="col">{t("columns.candidate")}</th>
                                <th scope="col">{t("columns.parityGroup")}</th>
                                <th scope="col">{t("columns.consent")}</th>
                                <th scope="col">{t("columns.warnings")}</th>
                                <th scope="col">{t("columns.decision")}</th>
                            </tr>
                        </thead>
                        <tbody>
                            {rows.map(c => <tr key={c.id}>
                                <td>{c.candidateName}</td>
                                <td>{c.parityGroup ? t(`parityGroups.${c.parityGroup}`) : null}</td>
                                <td>
                                    {c.consentAt
                                        ? <Badge tone="success"><FormattedDate value={c.consentAt}/></Badge>
                                        : c.candidateMemberId === memberId && !c.decision
                                            ? <ActionButton label={t("consent.action")}
                                                            variant="primary"
                                                            action={() => consentCandidacyAction(electionId, c.id)}/>
                                            : <Badge tone="muted">{t("consent.missing")}</Badge>}
                                </td>
                                <td>{c.warnings.map((w, i) => <Warning key={`${w.code}-${w.bodyId ?? i}`} warning={w}/>)}</td>
                                <td>
                                    {c.decision
                                        ? <>
                                            <Badge tone={c.decision === 'ACCEPTED' ? 'success' : 'danger'}>
                                                {t(`decisions.${c.decision}`)}
                                            </Badge>
                                            {c.decisionReference &&
                                                <div>{tc("fields.decisionReference")}: {c.decisionReference}</div>}
                                            {c.decisionReason && <div>{c.decisionReason}</div>}
                                        </>
                                        : canManage && verifying
                                            ? <VerificationForm electionId={electionId} candidacy={c}/>
                                            : <Badge tone="muted">{t("decisions.PENDING")}</Badge>}
                                </td>
                            </tr>)}
                        </tbody>
                    </TableWrap>}
            </section>;
        })}
    </>;
}
