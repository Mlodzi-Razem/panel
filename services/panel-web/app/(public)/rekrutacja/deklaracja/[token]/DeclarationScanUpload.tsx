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

import React, {useRef, useState} from "react";
import {useRouter} from "next/navigation";
import {useTranslations} from "next-intl";
import {CameraIcon, FilePdfIcon, UploadSimpleIcon} from "@phosphor-icons/react/ssr";
import Button from "@/components/button/Button";
import {Notice} from "@/components/page/Page";
import {DeclarationStatusKind} from "./DeclarationScreens";
import styles from "./DeclarationPage.module.scss";

const MAX_UPLOAD_BYTES = 10 * 1024 * 1024;
const ACCEPTED_TYPES = ["application/pdf", "image/jpeg", "image/png"];
const ACCEPTED_EXTENSIONS = [".pdf", ".jpg", ".jpeg", ".png"];

function acceptable(file: File): boolean {
    const name = file.name.toLowerCase();
    return ACCEPTED_TYPES.includes(file.type) || ACCEPTED_EXTENSIONS.some(extension => name.endsWith(extension));
}

export default function DeclarationScanUpload({token, onFatal}: {
    token: string;
    onFatal: (kind: DeclarationStatusKind) => void;
}) {
    const t = useTranslations("recruitmentDeclaration.upload");
    const [file, setFile] = useState<File | null>(null);
    const [dragging, setDragging] = useState(false);
    const [error, setError] = useState<string | null>(null);
    const [uploading, setUploading] = useState(false);
    const [sentOk, setSentOk] = useState(false);
    const fileInput = useRef<HTMLInputElement>(null);
    const router = useRouter();

    const pdfUrl = `/api/recruitment/declaration-form/${encodeURIComponent(token)}/pdf`;
    const scanUrl = `/api/recruitment/declaration-form/${encodeURIComponent(token)}/scan`;

    function pickFile(candidate: File | null | undefined) {
        if (!candidate) {
            return;
        }
        if (!acceptable(candidate)) {
            setError(t("errScanType"));
            setFile(null);
            return;
        }
        if (candidate.size > MAX_UPLOAD_BYTES) {
            setError(t("errFileSize"));
            setFile(null);
            return;
        }
        setError(null);
        setFile(candidate);
    }

    function clearFile() {
        setFile(null);
        setError(null);
        if (fileInput.current) {
            fileInput.current.value = "";
        }
    }

    async function send() {
        if (!file || uploading) {
            return;
        }
        setError(null);
        setUploading(true);
        try {
            const formData = new FormData();
            formData.append("file", file);
            const response = await fetch(scanUrl, {method: "POST", body: formData});
            if (response.status === 200) {
                setSentOk(true);
                router.refresh();
                return;
            }
            let code = "";
            try {
                code = String((await response.json()).code ?? "");
            } catch {
                code = "";
            }
            switch (code) {
                case "INVALID_FILE_TYPE":
                    setError(t("errScanType"));
                    setFile(null);
                    return;
                case "FILE_TOO_LARGE":
                case "FILE_MISSING":
                    setError(t("errFileSize"));
                    setFile(null);
                    return;
                case "SCAN_ALREADY_PENDING":
                    setError(t("errScanPending"));
                    return;
                case "TOKEN_EXPIRED":
                    onFatal("expired");
                    return;
                case "CASE_CLOSED":
                    onFatal("closed");
                    return;
                case "LINK_UNAVAILABLE":
                    onFatal("unavailable");
                    return;
                default:
                    setError(t("errUpload"));
            }
        } catch {
            setError(t("errUpload"));
        } finally {
            setUploading(false);
        }
    }

    return <section className={styles.card}>
        <h2 className={styles.cardTitle}>{t("handSignTitle")}</h2>
        <a className={styles.linkButton} href={pdfUrl} download="deklaracja-czlonkowska.pdf">
            <FilePdfIcon aria-hidden/>
            {t("handSignDownload")}
        </a>
        <div className={styles.dropzone + (dragging ? ` ${styles.dropzoneActive}` : "")}
             onDragOver={event => {
                 event.preventDefault();
                 setDragging(true);
             }}
             onDragLeave={() => setDragging(false)}
             onDrop={event => {
                 event.preventDefault();
                 setDragging(false);
                 pickFile(event.dataTransfer.files?.[0]);
             }}>
            <UploadSimpleIcon aria-hidden size={28} color="var(--color-primary)"/>
            <p className={styles.cardHint}>{t("scanDropLabel")}</p>
            <label className={styles.dropzoneButton}>
                <CameraIcon aria-hidden/>
                {t("scanChoose")}
                <input ref={fileInput}
                       type="file"
                       accept="application/pdf,image/jpeg,image/png,.pdf,.jpg,.jpeg,.png"
                       className={styles.visuallyHidden}
                       onChange={event => pickFile(event.target.files?.[0])}/>
            </label>
        </div>

        {file && !sentOk && <p className={styles.fileChip}>
            <FilePdfIcon aria-hidden/>
            <span>{file.name}</span>
            <Button variant="ghost" className={styles.fileChipRemove} onClick={clearFile}>
                {t("removeFile")}
            </Button>
        </p>}

        {error && <Notice tone="danger" role="alert"><p>{error}</p></Notice>}
        {sentOk && <Notice tone="success" role="status"><p className={styles.successText}>{t("scanSentOk")}</p></Notice>}

        {!sentOk && <div className={styles.actions}>
            <Button iconLeft={<UploadSimpleIcon aria-hidden/>} disabled={!file || uploading} onClick={send}>
                {t("scanSend")}
            </Button>
            {uploading && <span className={styles.progressStatus}>{t("scanUploading")}</span>}
        </div>}
    </section>;
}
