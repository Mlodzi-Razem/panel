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
import ActionButton from "@/components/form/ActionButton";
import ActionForm from "@/components/form/ActionForm";
import { TextAreaField } from "@/components/form/Fields";
import { Muted } from "@/components/page/Page";
import { FormattedCaseDate } from "@/components/recruitment/format";
import styles from "@/components/recruitment/recruitment.module.scss";
import { acceptDeclarationScanAction, rejectDeclarationScanAction } from "@/app/actions/recruitment";

export default function DeclarationScanReview({caseId, scan}: {
    caseId: number;
    scan: { id: number; mediaType: string; uploadedAt: string };
}) {
    const t = useTranslations("recruitment.scanReview");
    const router = useRouter();
    const [rejecting, setRejecting] = useState(false);

    const fileUrl = `/api/recruitment/cases/${caseId}/declaration-scans/${scan.id}/file`;
    const isImage = scan.mediaType.startsWith("image/");

    return <div className={styles.declarationLink}>
        <p><Muted>{t("uploadedAt")} <FormattedCaseDate value={scan.uploadedAt}/></Muted></p>
        {isImage
            ? <>
                {/* eslint-disable-next-line @next/next/no-img-element */}
                <img className={styles.scanImage} src={fileUrl} alt={t("previewTitle")}/>
            </>
            : <iframe className={styles.scanPreview} src={fileUrl} title={t("previewTitle")}/>}
        <div className={styles.dialogActions}>
            <a href={fileUrl} target="_blank" rel="noopener">{t("openFile")}</a>
            <ActionButton action={() => acceptDeclarationScanAction(caseId, scan.id)}
                          label={t("accept")}
                          variant="primary"
                          ariaLabel={t("acceptAria")}
                          onSuccess={() => router.refresh()}/>
            <Button variant="outline" ariaLabel={t("rejectAria")} onClick={() => setRejecting(true)}>
                {t("reject")}
            </Button>
        </div>
        <Dialog open={rejecting} title={t("rejectTitle")} onClose={() => setRejecting(false)}>
            <ActionForm action={rejectDeclarationScanAction.bind(null, caseId, scan.id)}
                        submitLabel={t("submitReject")}
                        ariaLabel={t("rejectTitle")}
                        onSuccess={() => {
                            setRejecting(false);
                            router.refresh();
                        }}
                        extraButtons={<Button variant="outline" onClick={() => setRejecting(false)}>
                            {t("cancel")}
                        </Button>}>
                <TextAreaField name="reason" label={t("reason")} required maxLength={500}/>
            </ActionForm>
        </Dialog>
    </div>;
}
