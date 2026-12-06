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

import React, { useState } from "react";
import { useRouter } from "next/navigation";
import { useTranslations } from "next-intl";
import Button from "@/components/button/Button";
import Dialog from "@/components/dialog/Dialog";
import ActionForm from "@/components/form/ActionForm";
import { CheckboxField, TextField } from "@/components/form/Fields";
import { Notice } from "@/components/page/Page";
import formStyles from "@/components/form/Form.module.scss";
import { approveResultFormAction, resolveTieFormAction } from "@/components/elections/trustees/actions";
import { FUNCTION_WARNING_CODES } from "@/panel-api/elections/types";

export function TieForm({electionId, tied}: { electionId: number; tied: { id: number; name: string }[] }) {
    const t = useTranslations("elections.trustees");
    const tc = useTranslations("elections");
    const router = useRouter();

    return <ActionForm action={async formData => {
        if (!window.confirm(t("tie.confirm"))) {
            return {ok: false, error: {status: 0, code: "CANCELLED", message: "CANCELLED"}};
        }
        return resolveTieFormAction(electionId, tied.map(entry => entry.id), formData);
    }}
                       submitLabel={t("tie.submit")}
                       ariaLabel={t("tie.title")}
                       onSuccess={() => router.refresh()}>
        {tied.map((entry, index) => <TextField key={entry.id}
                                               name={`rank-${entry.id}`}
                                               type="text"
                                               label={`${entry.name}: ${t("tie.rank")}`}
                                               defaultValue={String(index + 1)}
                                               maxLength={2}
                                               required/>)}
        <TextField name="decisionReference" label={tc("fields.decisionReference")} required maxLength={200}/>
        <TextField name="reason" label={tc("fields.reason")} maxLength={500}/>
    </ActionForm>;
}

export function ApprovalDialog({electionId, disabled}: { electionId: number; disabled: boolean }) {
    const t = useTranslations("elections.trustees.approval");
    const tc = useTranslations("elections");
    const router = useRouter();
    const [open, setOpen] = useState(false);

    return <>
        <Button variant="primary" disabled={disabled} onClick={() => setOpen(true)}>{t("open")}</Button>
        <Dialog open={open} title={t("title")} onClose={() => setOpen(false)}>
            <ActionForm action={formData => approveResultFormAction(electionId, formData)}
                        submitLabel={t("submit")}
                        ariaLabel={t("title")}
                        onSuccess={() => {
                            setOpen(false);
                            router.refresh();
                        }}
                        extraButtons={<Button variant="outline" onClick={() => setOpen(false)}>
                            {tc("actions.cancel")}
                        </Button>}>
                <Notice tone="warning" role="alert">{t("confirm")}</Notice>
                <TextField name="decisionReference" label={tc("fields.decisionReference")} required maxLength={200}/>
                <TextField name="termStart" type="date" label={t("termStart")} required/>
                <fieldset className={formStyles.field}>
                    <legend className={formStyles.label}>{t("warnings.legend")}</legend>
                    {FUNCTION_WARNING_CODES.map(code => <CheckboxField key={code}
                                                                       name="confirmedWarnings"
                                                                       value={code}
                                                                       label={t(`warnings.${code}`)}/>)}
                </fieldset>
            </ActionForm>
        </Dialog>
    </>;
}
